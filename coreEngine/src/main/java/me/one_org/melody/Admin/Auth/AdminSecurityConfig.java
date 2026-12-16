package me.one_org.melody.Admin.Auth;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfigurationSource;

/**
 * Admin API (/admin/**) aur audioProcessing webhooks (/webhook/**) ki alag security chain - app users ki
 * JWT chain se pehle (Order 1). Login wale endpoints khule, baaki ADMIN ya SUPER_ADMIN.
 * Service API keys: AUDIO_PROCESSING_API_KEY aur APPLICATION_API_KEY (koi default nahi - khaali key kabhi
 * admin access nahi deti).
 */
@Configuration
public class AdminSecurityConfig {

    @Bean
    @Order(1)
    public SecurityFilterChain adminSecurityFilterChain(
            HttpSecurity http,
            AdminAuthService auth,
            CorsConfigurationSource corsConfigurationSource,
            @Value("${admin.service-api-keys.audio-processing:${AUDIO_PROCESSING_API_KEY:}}") String audioKey,
            @Value("${admin.service-api-keys.application:${APPLICATION_API_KEY:}}") String appKey) throws Exception {
        http
            .securityMatcher("/admin/**", "/webhook/**")
            .cors(cors -> cors.configurationSource(corsConfigurationSource))
            .csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(new AdminAuthFilter(auth, List.of(audioKey, appKey)), UsernamePasswordAuthenticationFilter.class)
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> json(res, HttpStatus.UNAUTHORIZED,
                        "Authentication credentials were not provided."))
                .accessDeniedHandler((req, res, ex) -> json(res, HttpStatus.FORBIDDEN,
                        "You do not have permission to perform this action.")))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/admin/auth/login", "/admin/auth/register", "/admin/auth/verify-otp",
                        "/admin/auth/resend-otp", "/admin/auth/refresh-token", "/admin/auth/logout").permitAll()
                .anyRequest().hasAnyRole("ADMIN", "SUPER_ADMIN"));
        return http.build();
    }

    private static void json(jakarta.servlet.http.HttpServletResponse res, HttpStatus status, String message)
            throws java.io.IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.getWriter().write("{\"message\":\"" + message + "\"}");
    }
}
