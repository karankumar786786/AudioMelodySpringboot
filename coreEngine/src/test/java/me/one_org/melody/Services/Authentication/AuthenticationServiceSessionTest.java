package me.one_org.melody.Services.Authentication;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.Authentication;

import me.one_org.melody.Dto.Controllers.Authentication.RefreshTokenResponseDto;
import me.one_org.melody.Dto.Controllers.Authentication.VerifyOtpResponse;
import me.one_org.melody.Dto.Internal.JwtPayloadDto;
import me.one_org.melody.Dto.Internal.OtpDataDto;
import me.one_org.melody.Entity.User;
import me.one_org.melody.Enums.PurposeEnum;
import me.one_org.melody.Enums.RoleEnum;
import me.one_org.melody.Enums.StatusEnum;
import me.one_org.melody.Exceptions.UnauthorizedException;
import me.one_org.melody.Queue.MailQueue;
import me.one_org.melody.Services.Authentication.UserSessionStore.UserSession;
import me.one_org.melody.Support.InMemoryStateKv;
import me.one_org.melody.Repository.UsersRepository;
import me.one_org.melody.Services.General.PaginationMetaDataService;
import me.one_org.melody.Utils.HmacUtil;
import me.one_org.melody.Utils.JwtUtil;
import me.one_org.melody.Utils.OtpUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit test: AuthenticationService ko akele check karta hai (dependencies Mockito se nakli (mock) hain, taaki sirf isi class ka logic test ho).
 * Har @Test method ek behaviour check karta hai - method ka naam batata hai kya.
 */
@ExtendWith(MockitoExtension.class)
class AuthenticationServiceSessionTest {

    @Mock
    private UsersRepository usersRepository;

    @Mock
    private JwtUtil jwtUtil;

    @Mock
    private HmacUtil hmacUtil;

    @Mock
    private OtpUtil otpUtil;

    @Mock
    private OtpStore cache;

    @Mock
    private PaginationMetaDataService paginationMetaDataService;

    @Mock
    private MailQueue mailQueue;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private AuthenticationService authenticationService;

    /** Asli session / rotated stores, Redis ki jagah memory wala StateKv. */
    private UserSessionStore sessions;

    @BeforeEach
    void setUp() {
        InMemoryStateKv kv = new InMemoryStateKv();
        sessions = new UserSessionStore(kv);
        RotatedTokenStore rotatedTokens = new RotatedTokenStore(kv);
        authenticationService = new AuthenticationService(
                usersRepository, sessions, jwtUtil, hmacUtil, otpUtil,
                cache, paginationMetaDataService, mailQueue, eventPublisher, null, null, rotatedTokens
        );
    }

    private UserSession saved(String id, String deviceId, String refreshToken, LocalDateTime expiresAt) {
        LocalDateTime now = LocalDateTime.now();
        UserSession s = new UserSession(id, "user-100", deviceId, OtpStore.hash(refreshToken), null, null, null,
                now, expiresAt, now, now);
        if (expiresAt.isAfter(now)) {
            sessions.save(s);
        }
        return s;
    }

    @Test
    @DisplayName("Should create session with deviceId and tokens on successful OTP verification")
    void shouldCreateSessionOnVerifyOtp() {
        String tempToken = "valid-temp-token";
        String otp = "123456";
        String email = "john@example.com";
        String deviceId = "iphone-15-pro";

        when(hmacUtil.getMessageIfValid(tempToken)).thenReturn(email);
        OtpDataDto otpDto = new OtpDataDto(OtpStore.hash(otp), tempToken, email, "JohnDoe", PurposeEnum.LOGIN);
        when(cache.get(email)).thenReturn(Optional.of(otpDto));

        User user = User.builder()
                .id("user-100")
                .userName("JohnDoe")
                .email(email)
                .status(StatusEnum.ACTIVE)
                .build();
        when(usersRepository.findByEmail(email)).thenReturn(Optional.of(user));
        when(jwtUtil.generateAccessToken(any(Authentication.class))).thenReturn("access-token-5min");
        when(jwtUtil.generateRefreshToken(any(Authentication.class))).thenReturn("refresh-token-7days");
        VerifyOtpResponse response = authenticationService.verifyOtp(tempToken, otp, deviceId);

        assertThat(response.accessToken()).isEqualTo("access-token-5min");
        assertThat(response.refreshToken()).isEqualTo("refresh-token-7days");
        UserSession sess = sessions.find("user-100", deviceId).orElseThrow();
        assertThat(sess.holds("refresh-token-7days")).isTrue();
        // Raw token kabhi save nahi hota, sirf hash
        assertThat(sess.tokenHash()).isNotEqualTo("refresh-token-7days");
    }

    @Test
    @DisplayName("Should successfully reissue 5-min access token and rotated refresh token when session is valid")
    void shouldReissueTokensOnValidSession() {
        String oldRefreshToken = "rt-valid-1";
        String deviceId = "macbook-air-m3";

        JwtPayloadDto payload = new JwtPayloadDto("user-100", "JohnDoe", "john@example.com", RoleEnum.USER);
        when(jwtUtil.validateAndGetPayload(oldRefreshToken)).thenReturn(payload);

        User user = User.builder()
                .id("user-100")
                .userName("JohnDoe")
                .email("john@example.com")
                .status(StatusEnum.ACTIVE)
                .build();
        when(usersRepository.findById("user-100")).thenReturn(Optional.of(user));

        saved("sess-1", deviceId, oldRefreshToken, LocalDateTime.now().plusDays(5));

        when(jwtUtil.generateAccessToken(any(Authentication.class))).thenReturn("new-access-token-5min");
        when(jwtUtil.generateRefreshToken(any(Authentication.class))).thenReturn("new-refresh-token-7days");

        RefreshTokenResponseDto response = authenticationService.refreshToken(oldRefreshToken, deviceId);

        assertThat(response.accessToken()).isEqualTo("new-access-token-5min");
        assertThat(response.refreshToken()).isEqualTo("new-refresh-token-7days");
        UserSession after = sessions.find("user-100", deviceId).orElseThrow();
        assertThat(after.id()).isEqualTo("sess-1");
        assertThat(after.holds("new-refresh-token-7days")).isTrue();
        assertThat(after.expiresAt()).isAfter(LocalDateTime.now().plusDays(29));
    }

    @Test
    @DisplayName("Should reject and revoke session when old/reused refresh token is presented")
    void shouldRejectOldOrReusedRefreshToken() {
        String reusedRefreshToken = "rt-compromised-old";
        String deviceId = "macbook-air-m3";

        JwtPayloadDto payload = new JwtPayloadDto("user-100", "JohnDoe", "john@example.com", RoleEnum.USER);
        when(jwtUtil.validateAndGetPayload(reusedRefreshToken)).thenReturn(payload);

        User user = User.builder()
                .id("user-100")
                .userName("JohnDoe")
                .email("john@example.com")
                .status(StatusEnum.ACTIVE)
                .build();
        when(usersRepository.findById("user-100")).thenReturn(Optional.of(user));

        // Session ka token pehle hi "rt-current-rotated" ho chuka hai
        saved("sess-1", deviceId, "rt-current-rotated", LocalDateTime.now().plusDays(5));

        assertThatThrownBy(() -> authenticationService.refreshToken(reusedRefreshToken, deviceId))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("Invalid or reused refresh token");

        // Check: session band ho gaya (token chori ka khatra)
        assertThat(sessions.find("user-100", deviceId)).isEmpty();
    }

    @Test
    @DisplayName("Should allow refresh retry within grace period when network packet drops during rotation")
    void shouldAllowRetryWithinGracePeriodWhenNetworkDrops() {
        String originalToken = "rt-original-1";
        String deviceId = "laptop-mac";

        JwtPayloadDto payload = new JwtPayloadDto("user-100", "JohnDoe", "john@example.com", RoleEnum.USER);
        when(jwtUtil.validateAndGetPayload(originalToken)).thenReturn(payload);

        User user = User.builder()
                .id("user-100")
                .userName("JohnDoe")
                .email("john@example.com")
                .status(StatusEnum.ACTIVE)
                .build();
        when(usersRepository.findById("user-100")).thenReturn(Optional.of(user));

        saved("sess-100", deviceId, originalToken, LocalDateTime.now().plusDays(7));

        when(jwtUtil.generateAccessToken(any(Authentication.class))).thenReturn("acc-1", "acc-2");
        when(jwtUtil.generateRefreshToken(any(Authentication.class))).thenReturn("rt-rotated-2", "rt-rotated-3");

        // 1. Pehla refresh: rt-original-1 -> rt-rotated-2
        RefreshTokenResponseDto firstResponse = authenticationService.refreshToken(originalToken, deviceId);
        assertThat(firstResponse.accessToken()).isEqualTo("acc-1");
        assertThat(firstResponse.refreshToken()).isEqualTo("rt-rotated-2");
        assertThat(sessions.find("user-100", deviceId).orElseThrow().holds("rt-rotated-2")).isTrue();

        // 2. Network me response kho gaya, to app dobara rt-original-1 bhejta hai: grace me hai, phir se rotate
        RefreshTokenResponseDto retryResponse = authenticationService.refreshToken(originalToken, deviceId);
        assertThat(retryResponse.accessToken()).isEqualTo("acc-2");
        assertThat(retryResponse.refreshToken()).isEqualTo("rt-rotated-3");

        // Session delete NAHI hua kyunki grace time ke andar tha
        UserSession after = sessions.find("user-100", deviceId).orElseThrow();
        assertThat(after.id()).isEqualTo("sess-100");
        assertThat(after.holds("rt-rotated-3")).isTrue();

        // Jo rt-rotated-2 shayad doosre tab ke paas pahunch gaya tha, wo bhi abhi grace me chalta hai
        when(jwtUtil.validateAndGetPayload("rt-rotated-2")).thenReturn(payload);
        when(jwtUtil.generateRefreshToken(any(Authentication.class))).thenReturn("rt-rotated-4");
        assertThat(authenticationService.refreshToken("rt-rotated-2", deviceId).refreshToken()).isEqualTo("rt-rotated-4");
    }

    @Test
    @DisplayName("Should reject refresh request when session has expired in DB")
    void shouldRejectExpiredSession() {
        String token = "rt-expired";
        String deviceId = "device-old";

        JwtPayloadDto payload = new JwtPayloadDto("user-100", "JohnDoe", "john@example.com", RoleEnum.USER);
        when(jwtUtil.validateAndGetPayload(token)).thenReturn(payload);

        User user = User.builder()
                .id("user-100")
                .userName("JohnDoe")
                .email("john@example.com")
                .status(StatusEnum.ACTIVE)
                .build();
        when(usersRepository.findById("user-100")).thenReturn(Optional.of(user));

        // Redis TTL se expire hua session milta hi nahi
        saved("sess-1", deviceId, token, LocalDateTime.now().minusHours(1));

        assertThatThrownBy(() -> authenticationService.refreshToken(token, deviceId))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("Session not found");
    }

    @Test
    @DisplayName("Should delete session on logout to prevent infinite access from refresh token")
    void shouldDeleteSessionOnLogout() {
        String accessToken = "acc-token-123";
        String refreshToken = "rt-token-123";
        String deviceId = "device-123";

        JwtPayloadDto payload = new JwtPayloadDto("user-100", "JohnDoe", "john@example.com", RoleEnum.USER);
        when(jwtUtil.validateAndGetPayload(accessToken)).thenReturn(payload);

        saved("sess-1", deviceId, refreshToken, LocalDateTime.now().plusDays(7));
        saved("sess-2", "other-device", "rt-other", LocalDateTime.now().plusDays(7));

        authenticationService.logout(accessToken, refreshToken, deviceId);

        assertThat(sessions.find("user-100", deviceId)).isEmpty();
        assertThat(sessions.findByRefreshToken(refreshToken)).isEmpty();
        assertThat(sessions.list("user-100")).extracting(UserSession::deviceId).containsExactly("other-device");
    }

    @Test
    @DisplayName("Refresh lock is always released even when refresh fails so subsequent refreshes proceed")
    void shouldReleaseRefreshLockAfterFailure() {
        String badToken = "rt-bad";
        String goodToken = "rt-good";
        String deviceId = "dev-lock";

        JwtPayloadDto payload = new JwtPayloadDto("user-100", "JohnDoe", "john@example.com", RoleEnum.USER);
        when(jwtUtil.validateAndGetPayload(badToken)).thenReturn(payload);
        when(jwtUtil.validateAndGetPayload(goodToken)).thenReturn(payload);

        User user = User.builder().id("user-100").userName("JohnDoe").email("john@example.com").status(StatusEnum.ACTIVE).build();
        when(usersRepository.findById("user-100")).thenReturn(Optional.of(user));
        saved("sess-lock", deviceId, goodToken, LocalDateTime.now().plusDays(10));

        // 1. Failure (stale token not in grace) must still release lock
        assertThatThrownBy(() -> authenticationService.refreshToken(badToken, deviceId))
                .isInstanceOf(UnauthorizedException.class);
        assertThat(sessions.tryLockRefresh("user-100", deviceId, java.time.Duration.ofSeconds(2))).isTrue();
        sessions.unlockRefresh("user-100", deviceId);

        // 2. Re-save session and confirm refresh works cleanly and extends expiry to ~30 days
        saved("sess-lock", deviceId, goodToken, LocalDateTime.now().plusDays(10));
        when(jwtUtil.generateAccessToken(any(Authentication.class))).thenReturn("acc-ok");
        when(jwtUtil.generateRefreshToken(any(Authentication.class))).thenReturn("rt-ok-2");

        RefreshTokenResponseDto res = authenticationService.refreshToken(goodToken, deviceId);
        assertThat(res.refreshToken()).isEqualTo("rt-ok-2");
        assertThat(sessions.find("user-100", deviceId).orElseThrow().expiresAt())
                .isAfter(LocalDateTime.now().plusDays(29));
    }
}
