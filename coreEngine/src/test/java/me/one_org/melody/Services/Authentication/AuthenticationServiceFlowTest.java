package me.one_org.melody.Services.Authentication;

import java.time.Duration;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.Authentication;

import me.one_org.melody.Dto.Controllers.Authentication.LoginRequestDto;
import me.one_org.melody.Dto.Controllers.Authentication.RegisterRequestDto;
import me.one_org.melody.Dto.Controllers.Authentication.VerifyOtpResponse;
import me.one_org.melody.Dto.Internal.OtpDataDto;
import me.one_org.melody.Entity.User;
import me.one_org.melody.Enums.PurposeEnum;
import me.one_org.melody.Exceptions.BadRequestException;
import me.one_org.melody.Exceptions.ConflictException;
import me.one_org.melody.Exceptions.ResourceNotFoundException;
import me.one_org.melody.Queue.MailQueue;
import me.one_org.melody.Support.InMemoryStateKv;
import me.one_org.melody.Repository.UsersRepository;
import me.one_org.melody.Services.General.PaginationMetaDataService;
import me.one_org.melody.Utils.HmacUtil;
import me.one_org.melody.Utils.JwtUtil;
import me.one_org.melody.Utils.OtpUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit test: AuthenticationService ko akele check karta hai (dependencies Mockito se nakli (mock) hain, taaki sirf isi class ka logic test ho).
 * Har @Test method ek behaviour check karta hai - method ka naam batata hai kya.
 */
@ExtendWith(MockitoExtension.class)
class AuthenticationServiceFlowTest {

    @Mock
    private UsersRepository usersRepository;
    @Mock
    private HmacUtil hmacUtil;
    @Mock
    private OtpUtil otpUtil;
    @Mock
    private OtpStore cache;
    @Mock
    private JwtUtil jwtUtil;
    @Mock
    private PaginationMetaDataService paginationMetaDataService;
    @Mock
    private MailQueue mailQueue;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private AuthenticationService authenticationService;
    private UserSessionStore sessions;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        sessions = new UserSessionStore(new InMemoryStateKv());
        authenticationService = new AuthenticationService(
                usersRepository, sessions, jwtUtil, hmacUtil, otpUtil,
                cache, paginationMetaDataService, mailQueue, eventPublisher
        );
    }

    @Test
    @DisplayName("Should successfully register a new user and return tempToken")
    void shouldRegisterNewUser() {
        RegisterRequestDto request = new RegisterRequestDto("alice", "alice@melody.com");
        when(usersRepository.existsByEmail("alice@melody.com")).thenReturn(false);
        when(hmacUtil.hash("alice@melody.com")).thenReturn("hash-token-1");
        when(otpUtil.generateOtp()).thenReturn("123456");

        String tempToken = authenticationService.register(request);

        assertThat(tempToken).isEqualTo("hash-token-1");
        verify(cache).set(eq("alice@melody.com"), any(OtpDataDto.class), eq(Duration.ofMinutes(10)));
        verify(mailQueue).queueMail(any());
    }

    @Test
    @DisplayName("Should reject registration when email already exists")
    void shouldRejectDuplicateEmailRegistration() {
        RegisterRequestDto request = new RegisterRequestDto("alice", "alice@melody.com");
        when(usersRepository.existsByEmail("alice@melody.com")).thenReturn(true);

        assertThatThrownBy(() -> authenticationService.register(request))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Email already in use");
    }

    @Test
    @DisplayName("Should login existing user and return tempToken")
    void shouldLoginExistingUser() {
        LoginRequestDto request = new LoginRequestDto("bob@melody.com");
        User user = User.builder().id("u-bob").userName("bob").email("bob@melody.com").build();
        when(usersRepository.findByEmail("bob@melody.com")).thenReturn(Optional.of(user));
        when(hmacUtil.hash("bob@melody.com")).thenReturn("hash-token-bob");
        when(otpUtil.generateOtp()).thenReturn("654321");

        String tempToken = authenticationService.login(request);

        assertThat(tempToken).isEqualTo("hash-token-bob");
        verify(cache).set(eq("bob@melody.com"), any(OtpDataDto.class), eq(Duration.ofMinutes(10)));
        verify(mailQueue).queueMail(any());
    }

    @Test
    @DisplayName("Should fail login if user does not exist")
    void shouldFailLoginForNonExistentUser() {
        LoginRequestDto request = new LoginRequestDto("ghost@melody.com");
        when(usersRepository.findByEmail("ghost@melody.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authenticationService.login(request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("User not found");
    }

    @Test
    @DisplayName("Should reject verifyOtp when token is invalid or expired")
    void shouldRejectVerifyOtpOnInvalidToken() {
        when(hmacUtil.getMessageIfValid("invalid-temp-token")).thenReturn(null);

        assertThatThrownBy(() -> authenticationService.verifyOtp("invalid-temp-token", "123456", "device-1"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Token validation failed");
    }

    @Test
    @DisplayName("Should reject verifyOtp when OTP is expired in cache")
    void shouldRejectVerifyOtpOnExpiredOtp() {
        when(hmacUtil.getMessageIfValid("valid-temp")).thenReturn("user@melody.com");
        when(cache.get("user@melody.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authenticationService.verifyOtp("valid-temp", "123456", "device-1"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("OTP has expired");
    }

    @Test
    @DisplayName("Should reject verifyOtp when OTP does not match")
    void shouldRejectVerifyOtpOnMismatchedOtp() {
        when(hmacUtil.getMessageIfValid("valid-temp")).thenReturn("user@melody.com");
        OtpDataDto otpData = new OtpDataDto(OtpStore.hash("654321"), "valid-temp", "user@melody.com", "user", PurposeEnum.LOGIN);
        when(cache.get("user@melody.com")).thenReturn(Optional.of(otpData));

        assertThatThrownBy(() -> authenticationService.verifyOtp("valid-temp", "111111", "device-1"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Invalid OTP");
    }

    @Test
    @DisplayName("Should verifyOtp successfully for new user, create User, and issue tokens")
    void shouldVerifyOtpForNewUser() {
        when(hmacUtil.getMessageIfValid("valid-temp")).thenReturn("newbie@melody.com");
        OtpDataDto otpData = new OtpDataDto(OtpStore.hash("123456"), "valid-temp", "newbie@melody.com", "newbie", PurposeEnum.REGISTER);
        when(cache.get("newbie@melody.com")).thenReturn(Optional.of(otpData));
        when(usersRepository.findByEmail("newbie@melody.com")).thenReturn(Optional.empty());
        when(jwtUtil.generateAccessToken(any(Authentication.class))).thenReturn("access-jwt");
        when(jwtUtil.generateRefreshToken(any(Authentication.class))).thenReturn("refresh-jwt");

        VerifyOtpResponse response = authenticationService.verifyOtp("valid-temp", "123456", "dev-1");

        assertThat(response.isNewUser()).isTrue();
        assertThat(response.accessToken()).isEqualTo("access-jwt");
        assertThat(response.refreshToken()).isEqualTo("refresh-jwt");
        verify(usersRepository).save(any(User.class));
        assertThat(sessions.list(sessions.findByRefreshToken("refresh-jwt").orElseThrow().userId())).hasSize(1);
        verify(eventPublisher).publishEvent(any(me.one_org.melody.Events.TelemetryEvents.UserRegisteredEvent.class));
        verify(cache).delete("newbie@melody.com");
    }

    @Test
    @DisplayName("Should logout from all devices when allDevices is true")
    void shouldLogoutFromAllDevices() {
        when(jwtUtil.validateAndGetPayload("mock-access-token"))
                .thenReturn(new me.one_org.melody.Dto.Internal.JwtPayloadDto("user-123", "test@melody.com", "test", me.one_org.melody.Enums.RoleEnum.USER));

        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        for (String d : java.util.List.of("dev-1", "dev-2")) {
            sessions.save(new UserSessionStore.UserSession("s-" + d, "user-123", d, OtpStore.hash("rt-" + d), null, null,
                    null, now, now.plusDays(7), now, now));
        }

        authenticationService.logout("mock-access-token", "mock-refresh-token", "dev-1", true);

        assertThat(sessions.list("user-123")).isEmpty();
    }

    @Test
    @DisplayName("Should return valid SessionStatusDto when token is valid")
    void shouldReturnSessionStatus() {
        when(jwtUtil.validateAndGetPayload("valid-token"))
                .thenReturn(new me.one_org.melody.Dto.Internal.JwtPayloadDto("user-123", "test", "test@melody.com", me.one_org.melody.Enums.RoleEnum.USER));

        me.one_org.melody.Dto.Controllers.Authentication.SessionStatusDto status = authenticationService.getSessionStatus("valid-token");

        assertThat(status.isAuthenticated()).isTrue();
        assertThat(status.userId()).isEqualTo("user-123");
        assertThat(status.email()).isEqualTo("test@melody.com");
    }

    @Test
    @DisplayName("Should return unauthenticated SessionStatusDto when token is null or empty")
    void shouldReturnUnauthenticatedSessionStatus() {
        me.one_org.melody.Dto.Controllers.Authentication.SessionStatusDto status = authenticationService.getSessionStatus(null);

        assertThat(status.isAuthenticated()).isFalse();
        assertThat(status.userId()).isNull();
    }
}
