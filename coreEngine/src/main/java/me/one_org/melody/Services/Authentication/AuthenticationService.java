package me.one_org.melody.Services.Authentication;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Dto.Controllers.Authentication.LoginRequestDto;
import me.one_org.melody.Dto.Controllers.Authentication.RefreshTokenResponseDto;
import me.one_org.melody.Dto.Controllers.Authentication.RegisterRequestDto;
import me.one_org.melody.Dto.Controllers.Authentication.SessionStatusDto;
import me.one_org.melody.Dto.Controllers.Authentication.VerifyOtpResponse;
import me.one_org.melody.Dto.Internal.JwtPayloadDto;
import me.one_org.melody.Dto.Internal.OtpDataDto;
import me.one_org.melody.Dto.Queue.MailQueueDto;
import me.one_org.melody.Entity.User;
import me.one_org.melody.Enums.PurposeEnum;
import me.one_org.melody.Exceptions.BadRequestException;
import me.one_org.melody.Exceptions.ConflictException;
import me.one_org.melody.Exceptions.ResourceNotFoundException;
import me.one_org.melody.Exceptions.UnauthorizedException;
import me.one_org.melody.Queue.MailQueue;
import me.one_org.melody.Repository.UsersRepository;
import me.one_org.melody.Security.CustomUserDetails;
import me.one_org.melody.Services.Authentication.UserSessionStore.UserSession;
import me.one_org.melody.Services.General.PaginationMetaDataService;
import me.one_org.melody.Utils.HmacUtil;
import me.one_org.melody.Utils.JwtUtil;
import me.one_org.melody.Utils.OtpUtil;

/**
 * Login ka poora logic (OTP se, password nahi):
 *
 * 1. register / login: OTP banao, Redis me 10 minute ke liye rakho (sirf hash), email queue me daalo,
 *    aur tempToken (email chhupa hua signed token) lautao.
 * 2. verifyOtp: tempToken se email nikalo, OTP match karo (5 galat try = OTP khatam).
 *    Naya user ho to users table me banao. Phir access + refresh token, aur is device ka session Redis me (sirf token ka hash).
 * 3. refreshToken: refresh token session se match karo, naye tokens do ("rotation" - purana bekaar).
 *    Network glitch me app purana token dobara bheje to 7 din ki grace me maan lete hain.
 * 4. logout: access token blacklist (Redis, token ke bache time tak), session hatao.
 *
 * Rate limits (IP ke hisaab se, server ki memory me): register 10/min, login 15/min, verify 20/min, resend 5/min,
 * aur resend ke beech 60 second cooldown.
 *
 * Service = asli business logic. Controller isko call karta hai, ye repositories (DB) aur
 * bahar ki services use karta hai.
 */
@Service
@Slf4j
public class AuthenticationService {

    private final UsersRepository usersRepository;
    private final UserSessionStore sessions;
    private final JwtUtil jwtUtil;
    private final HmacUtil hmacUtil;
    private final OtpUtil otpUtil;
    private final OtpStore cache;
    private final PaginationMetaDataService paginationMetaDataService;
    private final MailQueue mailQueue;
    private final ApplicationEventPublisher eventPublisher;
    private final RateLimiterService rateLimiterService;
    private final TokenBlacklistService tokenBlacklistService;
    private final RotatedTokenStore rotatedTokens;

    private static final long DEFAULT_REFRESH_DAYS = 30;
    private static final Duration REFRESH_LOCK_TTL = Duration.ofSeconds(3);

    private final long refreshTokenDays;
    private final Duration rotationGraceDuration;

    /** Main constructor (Spring isko use karta hai). */
    @Autowired
    public AuthenticationService(UsersRepository usersRepository, UserSessionStore sessions,
            JwtUtil jwtUtil, HmacUtil hmacUtil, OtpUtil otpUtil,
            OtpStore cache, PaginationMetaDataService paginationMetaDataService, MailQueue mailQueue,
            ApplicationEventPublisher eventPublisher,
            RateLimiterService rateLimiterService,
            TokenBlacklistService tokenBlacklistService,
            @Autowired(required = false) RotatedTokenStore rotatedTokens,
            @Value("${auth.refresh-token-days:30}") long refreshTokenDays) {
        this.usersRepository = usersRepository;
        this.sessions = sessions;
        this.jwtUtil = jwtUtil;
        this.hmacUtil = hmacUtil;
        this.otpUtil = otpUtil;
        this.cache = cache;
        this.paginationMetaDataService = paginationMetaDataService;
        this.mailQueue = mailQueue;
        this.eventPublisher = eventPublisher;
        this.rateLimiterService = rateLimiterService;
        this.tokenBlacklistService = tokenBlacklistService;
        this.rotatedTokens = rotatedTokens;
        this.refreshTokenDays = refreshTokenDays > 0 ? refreshTokenDays : DEFAULT_REFRESH_DAYS;
        this.rotationGraceDuration = Duration.ofDays(this.refreshTokenDays);
    }

    public AuthenticationService(UsersRepository usersRepository, UserSessionStore sessions,
            JwtUtil jwtUtil, HmacUtil hmacUtil, OtpUtil otpUtil,
            OtpStore cache, PaginationMetaDataService paginationMetaDataService, MailQueue mailQueue,
            ApplicationEventPublisher eventPublisher,
            RateLimiterService rateLimiterService,
            TokenBlacklistService tokenBlacklistService,
            RotatedTokenStore rotatedTokens) {
        this(usersRepository, sessions, jwtUtil, hmacUtil, otpUtil,
             cache, paginationMetaDataService, mailQueue, eventPublisher,
             rateLimiterService, tokenBlacklistService, rotatedTokens, DEFAULT_REFRESH_DAYS);
    }

    public AuthenticationService(UsersRepository usersRepository, UserSessionStore sessions,
            JwtUtil jwtUtil, HmacUtil hmacUtil, OtpUtil otpUtil,
            OtpStore cache, PaginationMetaDataService paginationMetaDataService, MailQueue mailQueue,
            ApplicationEventPublisher eventPublisher,
            RateLimiterService rateLimiterService,
            TokenBlacklistService tokenBlacklistService) {
        this(usersRepository, sessions, jwtUtil, hmacUtil, otpUtil,
             cache, paginationMetaDataService, mailQueue, eventPublisher,
             rateLimiterService, tokenBlacklistService, null);
    }

    public AuthenticationService(UsersRepository usersRepository, UserSessionStore sessions,
            JwtUtil jwtUtil, HmacUtil hmacUtil, OtpUtil otpUtil,
            OtpStore cache, PaginationMetaDataService paginationMetaDataService, MailQueue mailQueue,
            ApplicationEventPublisher eventPublisher) {
        this(usersRepository, sessions, jwtUtil, hmacUtil, otpUtil,
             cache, paginationMetaDataService, mailQueue, eventPublisher, null, null, null);
    }

    /** Register, bina IP ke (rate limit nahi lagti). */
    public String register(RegisterRequestDto request) {
        return register(request, null);
    }

    /** Naya account: email pehle se ho to 409. OTP bhejo, tempToken lautao. */
    public String register(RegisterRequestDto request, String clientIp) {
        if (rateLimiterService != null && clientIp != null && !clientIp.isBlank()) {
            rateLimiterService.checkRateLimit("ratelimit:auth:register:" + clientIp, 10, Duration.ofMinutes(1));
        }

        if (usersRepository.existsByEmail(request.email())) {
            throw new ConflictException("Email already in use");
        }
        String tempToken = hmacUtil.hashTempToken(request.email());
        if (tempToken == null || tempToken.isBlank()) {
            tempToken = hmacUtil.hash(request.email());
        }
        String otp = otpUtil.generateOtp();
        OtpDataDto data = new OtpDataDto(otp, tempToken, request.email(), request.userName(), PurposeEnum.REGISTER, 0);
        MailQueueDto mqd = new MailQueueDto(request.email(), PurposeEnum.REGISTER.name(), otp);
        mailQueue.queueMail(mqd);
        cache.set(data.email(), data, Duration.ofMinutes(10));
        return tempToken;
    }

    /** Login, bina IP ke. */
    public String login(LoginRequestDto request) {
        return login(request, null);
    }

    /** Login: user na mile to 404. OTP bhejo, tempToken lautao. */
    public String login(LoginRequestDto request, String clientIp) {
        if (rateLimiterService != null && clientIp != null && !clientIp.isBlank()) {
            rateLimiterService.checkRateLimit("ratelimit:auth:login:" + clientIp, 15, Duration.ofMinutes(1));
        }

        User user = usersRepository.findByEmail(request.email())
                .orElseThrow(() -> new ResourceNotFoundException("User not found with email: " + request.email()));
        String tempToken = hmacUtil.hashTempToken(user.getEmail());
        if (tempToken == null || tempToken.isBlank()) {
            tempToken = hmacUtil.hash(user.getEmail());
        }
        String otp = otpUtil.generateOtp();
        OtpDataDto data = new OtpDataDto(otp, tempToken, user.getEmail(), user.getUserName(), PurposeEnum.LOGIN, 0);
        MailQueueDto mqd = new MailQueueDto(user.getEmail(), PurposeEnum.LOGIN.name(), otp);
        mailQueue.queueMail(mqd);
        cache.set(data.email(), data, Duration.ofMinutes(10));
        return tempToken;
    }

    /** Verify, bina device details ke. */
    @Transactional
    public VerifyOtpResponse verifyOtp(String tempToken, String otp, String deviceId) {
        return verifyOtp(tempToken, otp, deviceId, null, null, null);
    }

    /** Verify, bina location ke. */
    @Transactional
    public VerifyOtpResponse verifyOtp(String tempToken, String otp, String deviceId, String deviceName, String clientIp) {
        return verifyOtp(tempToken, otp, deviceId, deviceName, clientIp, null);
    }

    /**
     * OTP verify karke login karo (upar class doc ka step 2).
     * Galat OTP: "X attempts remaining" (400); 5 galat = OTP delete. Expire = 400.
     */
    @Transactional
    public VerifyOtpResponse verifyOtp(String tempToken, String otp, String deviceId, String deviceName, String clientIp, String location) {
        if (rateLimiterService != null && clientIp != null && !clientIp.isBlank()) {
            rateLimiterService.checkRateLimit("ratelimit:auth:verify-otp:" + clientIp, 20, Duration.ofMinutes(1));
        }

        String email = hmacUtil.getTempTokenEmail(tempToken);
        if (email == null) {
            email = hmacUtil.getMessageIfValid(tempToken);
        }
        if (email == null) {
            throw new BadRequestException("Token validation failed");
        }

        Optional<OtpDataDto> otpDto = cache.get(email);
        if (otpDto.isEmpty()) {
            throw new BadRequestException("OTP has expired. Please request a new verification code");
        }
        OtpDataDto data = otpDto.get();
        if (!data.email().equals(email)) {
            throw new BadRequestException("Token validation failed");
        }

        if (!OtpStore.matches(data.otp(), otp)) {
            int attempts = data.attempts() + 1;
            if (attempts >= 5) {
                cache.delete(email);
                throw new BadRequestException("Maximum verification attempts exceeded. Please request a new verification code.");
            }
            cache.setAttempts(data.email(), attempts);
            throw new BadRequestException("Invalid OTP. " + (5 - attempts) + " attempt(s) remaining.");
        }

        Optional<User> existingUser = usersRepository.findByEmail(data.email());
        User user;
        boolean isNewUser = existingUser.isEmpty();
        if (existingUser.isPresent()) {
            user = existingUser.get();
        } else {
            user = User.builder()
                    .id(UUID.randomUUID().toString())
                    .userName(data.userName())
                    .email(data.email())
                    .build();
            usersRepository.save(user);
            paginationMetaDataService.evict("UsersEntity");
            eventPublisher.publishEvent(new me.one_org.melody.Events.TelemetryEvents.UserRegisteredEvent(user.getId()));
        }
        cache.delete(email);

        CustomUserDetails userDetails = new CustomUserDetails(user);
        Authentication auth = new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());

        // Access token (1 ghanta) aur refresh token (sliding 30 din default) banao
        String accessToken = jwtUtil.generateAccessToken(auth);
        String refreshToken = jwtUtil.generateRefreshToken(auth);

        if (deviceId == null || deviceId.isBlank()) {
            throw new BadRequestException("Device ID is required");
        }
        LocalDateTime expiresAt = LocalDateTime.now().plusDays(refreshTokenDays);

        // Same device pe dobara login = wahi session naye token ke saath (id aur createdAt wahi rehte hain)
        LocalDateTime now = LocalDateTime.now();
        UserSession old = sessions.find(user.getId(), deviceId).orElse(null);
        sessions.save(new UserSession(
                old != null ? old.id() : UUID.randomUUID().toString(),
                user.getId(), deviceId, OtpStore.hash(refreshToken),
                pick(deviceName, old == null ? null : old.deviceName()),
                pick(clientIp, old == null ? null : old.ipAddress()),
                pick(location, old == null ? null : old.location()),
                now, expiresAt, old != null ? old.createdAt() : now, now));

        return new VerifyOtpResponse(accessToken, refreshToken, isNewUser);
    }

    /** Resend, bina IP ke. */
    public String resendOtp(String tempToken) {
        return resendOtp(tempToken, null);
    }

    /**
     * Naya OTP bhejo. Pichla OTP data expire ho gaya ho par user exist kare to LOGIN maan lo.
     * 60 second ka cooldown lagta hai. Naya tempToken lautata hai.
     */
    public String resendOtp(String tempToken, String clientIp) {
        if (rateLimiterService != null && clientIp != null && !clientIp.isBlank()) {
            rateLimiterService.checkRateLimit("ratelimit:auth:resend-otp:" + clientIp, 5, Duration.ofMinutes(1));
        }

        String email = hmacUtil.getTempTokenEmail(tempToken);
        if (email == null) {
            email = hmacUtil.getMessageIfValid(tempToken);
        }
        if (email == null) {
            throw new BadRequestException("Invalid or expired verification token");
        }

        if (rateLimiterService != null) {
            rateLimiterService.checkCooldown("cooldown:resend_otp:" + email);
        }

        Optional<OtpDataDto> otpDto = cache.get(email);
        OtpDataDto data;
        if (otpDto.isPresent()) {
            data = otpDto.get();
        } else {
            Optional<User> existingUser = usersRepository.findByEmail(email);
            if (existingUser.isPresent()) {
                User user = existingUser.get();
                data = new OtpDataDto(
                        otpUtil.generateOtp(),
                        tempToken,
                        user.getEmail(),
                        user.getUserName() != null ? user.getUserName() : "User",
                        PurposeEnum.LOGIN,
                        0);
            } else {
                throw new BadRequestException("Verification session has expired. Please sign up or log in again");
            }
        }

        String newOtp = otpUtil.generateOtp();
        PurposeEnum purpose = data.Purpose() != null ? data.Purpose() : PurposeEnum.LOGIN;
        String newTempToken = hmacUtil.hashTempToken(data.email());
        if (newTempToken == null || newTempToken.isBlank()) {
            newTempToken = tempToken;
        }

        OtpDataDto updatedData = new OtpDataDto(newOtp, newTempToken, data.email(), data.userName(), purpose, 0);
        MailQueueDto mqd = new MailQueueDto(data.email(), purpose.name(), newOtp);
        mailQueue.queueMail(mqd);
        cache.set(data.email(), updatedData, Duration.ofMinutes(10));

        if (rateLimiterService != null) {
            rateLimiterService.setCooldown("cooldown:resend_otp:" + email, Duration.ofSeconds(60));
        }

        return newTempToken;
    }

    /** Refresh, bina IP ke. */
    @Transactional
    public RefreshTokenResponseDto refreshToken(String refreshToken, String deviceId) {
        return refreshToken(refreshToken, deviceId, null);
    }

    /** Refresh token se naye tokens (upar class doc ka step 3). Galat / expire token = 401. */
    @Transactional
    public RefreshTokenResponseDto refreshToken(String refreshToken, String deviceId, String clientIp) {
        if (refreshToken == null || refreshToken.isBlank()) {
            log.warn("[AUTH-REFRESH] rejected reason=refresh_token_missing device={}", shortId(deviceId));
            throw new UnauthorizedException("Refresh token is required");
        }
        if (deviceId == null || deviceId.isBlank()) {
            log.warn("[AUTH-REFRESH] rejected reason=device_id_missing");
            throw new UnauthorizedException("Device ID is required");
        }
        String lockedUserId = null;
        boolean locked = false;
        try {
            JwtPayloadDto payload = jwtUtil.validateAndGetPayload(refreshToken);
            User user = usersRepository.findById(payload.id())
                    .orElseThrow(() -> {
                        log.warn("[AUTH-REFRESH] rejected reason=user_missing user={} device={}", shortId(payload.id()), shortId(deviceId));
                        return new UnauthorizedException("User not found or inactive");
                    });

            if (user.getStatus() != me.one_org.melody.Enums.StatusEnum.ACTIVE) {
                log.warn("[AUTH-REFRESH] rejected reason=user_inactive user={} device={}", shortId(user.getId()), shortId(deviceId));
                throw new UnauthorizedException("User account is inactive or blocked");
            }

            // Serialize concurrent refreshes for the same (userId, deviceId) to prevent rotation races
            lockedUserId = user.getId();
            locked = sessions.tryLockRefresh(lockedUserId, deviceId, REFRESH_LOCK_TTL);
            if (!locked) {
                for (int i = 0; i < 5 && !locked; i++) {
                    try {
                        Thread.sleep(50);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                    locked = sessions.tryLockRefresh(lockedUserId, deviceId, REFRESH_LOCK_TTL);
                }
            }

            UserSession session = sessions.find(user.getId(), deviceId)
                    .orElseThrow(() -> {
                        log.warn("[AUTH-REFRESH] rejected reason=session_not_found user={} device={}", shortId(user.getId()), shortId(deviceId));
                        return new UnauthorizedException("Session not found for device");
                    });

            // Refresh token session wale se match hona chahiye - purana (rotated) token dobara na chale
            if (!session.holds(refreshToken)) {
                if (!isTokenInGracePeriod(refreshToken, session.id())) {
                    log.warn("[AUTH-REFRESH] rejected reason=stale_not_in_grace user={} device={} session={}",
                            shortId(user.getId()), shortId(deviceId), shortId(session.id()));
                    sessions.delete(user.getId(), deviceId);
                    throw new UnauthorizedException("Invalid or reused refresh token");
                }
                log.info("Refresh token grace period hit for user [{}] device [{}]", user.getId(), deviceId);
                recordRotatedHash(session.tokenHash(), session.id());
            }

            // Session expire to nahi hua?
            if (session.expiresAt().isBefore(LocalDateTime.now())) {
                log.warn("[AUTH-REFRESH] rejected reason=session_expired user={} device={}", shortId(user.getId()), shortId(deviceId));
                sessions.delete(user.getId(), deviceId);
                throw new UnauthorizedException("Session has expired");
            }

            CustomUserDetails userDetails = new CustomUserDetails(user);
            Authentication auth = new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());

            // Naye tokens: 1 ghante ka access token aur naya sliding refresh token (rotation)
            String newAccessToken = jwtUtil.generateAccessToken(auth);
            String newRefreshToken = jwtUtil.generateRefreshToken(auth);

            // Purana token grace list me rakho, taaki network glitch / tab race me user logout na ho
            recordRotatedToken(refreshToken, session.id());

            LocalDateTime now = LocalDateTime.now();
            sessions.save(new UserSession(session.id(), session.userId(), session.deviceId(),
                    OtpStore.hash(newRefreshToken), session.deviceName(), pick(clientIp, session.ipAddress()),
                    session.location(), now, now.plusDays(refreshTokenDays), session.createdAt(), now));

            return new RefreshTokenResponseDto(newAccessToken, newRefreshToken);
        } catch (UnauthorizedException e) {
            throw e;
        } catch (Exception e) {
            log.warn("[AUTH-REFRESH] rejected reason=jwt_invalid device={} err={}", shortId(deviceId), e.getClass().getSimpleName());
            throw new UnauthorizedException("Invalid or expired refresh token: " + e.getMessage());
        } finally {
            if (locked && lockedUserId != null) {
                sessions.unlockRefresh(lockedUserId, deviceId);
            }
        }
    }

    /** Is device se logout. */
    @Transactional
    public void logout(String accessToken, String refreshToken, String deviceId) {
        logout(accessToken, refreshToken, deviceId, false);
    }

    /** Logout: access token blacklist karo, aur session(s) hatao. allDevices = true to har device se. */
    @Transactional
    public void logout(String accessToken, String refreshToken, String deviceId, boolean allDevices) {
        if (deviceId == null || deviceId.isBlank()) {
            throw new BadRequestException("Device ID is required");
        }

        // Access token turant band: uski jti blacklist me daalo
        if (accessToken != null && !accessToken.isBlank() && tokenBlacklistService != null) {
            String jti = jwtUtil.extractJti(accessToken);
            if (jti != null && !jti.isBlank()) {
                long remainingSeconds = jwtUtil.getRemainingSeconds(accessToken);
                if (remainingSeconds > 0) {
                    tokenBlacklistService.blacklistToken(jti, Duration.ofSeconds(remainingSeconds));
                }
            }
        }

        String userId = null;
        if (accessToken != null && !accessToken.isBlank()) {
            try {
                JwtPayloadDto payload = jwtUtil.validateAndGetPayload(accessToken);
                userId = payload.id();
            } catch (Exception ignored) {
            }
        }
        if (userId == null && refreshToken != null && !refreshToken.isBlank()) {
            try {
                JwtPayloadDto payload = jwtUtil.validateAndGetPayload(refreshToken);
                userId = payload.id();
            } catch (Exception ignored) {
            }
        }

        if (allDevices) {
            if (userId != null && !userId.isBlank()) {
                sessions.deleteAll(userId);
            } else if (refreshToken != null && !refreshToken.isBlank()) {
                sessions.findByRefreshToken(refreshToken).ifPresent(s -> sessions.deleteAll(s.userId()));
            }
        } else {
            if (refreshToken != null && !refreshToken.isBlank()) {
                invalidateRotatedToken(refreshToken);
                sessions.findByRefreshToken(refreshToken).ifPresent(s -> sessions.delete(s.userId(), s.deviceId()));
            }
            if (userId != null && !userId.isBlank()) {
                sessions.delete(userId, deviceId);
            }
        }
    }

    /** Nayi value ho to wo, warna purani. */
    private static String pick(String fresh, String old) {
        return fresh != null && !fresh.isBlank() ? fresh : old;
    }

    private static String shortId(String id) {
        if (id == null || id.isBlank()) return "-";
        return id.length() <= 8 ? id : id.substring(0, 8);
    }

    /** Purane (rotate hue) refresh token ko grace list me rakho (Redis, sirf hash). */
    private void recordRotatedToken(String oldToken, String sessionId) {
        if (oldToken == null || sessionId == null || rotatedTokens == null) return;
        try {
            rotatedTokens.record(oldToken, sessionId, rotationGraceDuration);
        } catch (Exception e) {
            log.warn("Could not record rotated refresh token: {}", e.getMessage());
        }
    }

    /** Jiska sirf hash pata hai us token ko grace list me rakho. */
    private void recordRotatedHash(String tokenHash, String sessionId) {
        if (tokenHash == null || sessionId == null || rotatedTokens == null) return;
        try {
            rotatedTokens.recordHash(tokenHash, sessionId, rotationGraceDuration);
        } catch (Exception e) {
            log.warn("Could not record rotated refresh token: {}", e.getMessage());
        }
    }

    /** Kya ye purana token isi session ka hai aur abhi grace me hai? */
    private boolean isTokenInGracePeriod(String token, String sessionId) {
        if (token == null || sessionId == null || rotatedTokens == null) return false;
        try {
            return rotatedTokens.inGrace(token, sessionId);
        } catch (Exception e) {
            log.warn("Could not read rotated refresh token: {}", e.getMessage());
            return false;
        }
    }

    /** Token ko grace list se hatao. */
    private void invalidateRotatedToken(String token) {
        if (token == null || rotatedTokens == null) return;
        try {
            rotatedTokens.remove(token);
        } catch (Exception ignored) {}
    }

    /** Website ke liye: ye access token valid hai? Blacklisted / galat / expire = logged-out. */
    public SessionStatusDto getSessionStatus(String accessToken) {
        if (accessToken == null || accessToken.isBlank()) {
            return SessionStatusDto.unauthenticated();
        }
        try {
            String jti = jwtUtil.extractJti(accessToken);
            if (jti != null && tokenBlacklistService != null && tokenBlacklistService.isBlacklisted(jti)) {
                return SessionStatusDto.unauthenticated();
            }
            JwtPayloadDto payload = jwtUtil.validateAndGetPayload(accessToken);
            if (payload == null || payload.id() == null) {
                return SessionStatusDto.unauthenticated();
            }
            return SessionStatusDto.authenticated(payload.id(), payload.email(), payload.userName());
        } catch (Exception e) {
            return SessionStatusDto.unauthenticated();
        }
    }
}
