package com.pulsewiki.common.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.repository.UserRepository;
import com.pulsewiki.auth.security.JwtAuthFilter;
import com.pulsewiki.auth.security.JwtService;
import com.pulsewiki.common.dto.response.ApiErrorResponse;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final ObjectProvider<JwtService> jwtServiceProvider;
    private final ObjectProvider<UserRepository> userRepositoryProvider;
    private final ObjectProvider<OrganizationRepository> organizationRepositoryProvider;
    private final ObjectMapper objectMapper;

    public SecurityConfig(
            ObjectProvider<JwtService> jwtServiceProvider,
            ObjectProvider<UserRepository> userRepositoryProvider,
            ObjectProvider<OrganizationRepository> organizationRepositoryProvider,
            ObjectMapper objectMapper
    ) {
        this.jwtServiceProvider = jwtServiceProvider;
        this.userRepositoryProvider = userRepositoryProvider;
        this.organizationRepositoryProvider = organizationRepositoryProvider;
        this.objectMapper = objectMapper;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(eh -> eh
                        .authenticationEntryPoint((req, res, ex) -> writeError(
                                res,
                                HttpStatus.UNAUTHORIZED,
                                "AUTH_TOKEN_REVOKED",
                                "Yêu cầu xác thực để truy cập tài nguyên này."
                        ))
                        .accessDeniedHandler((req, res, ex) -> writeError(
                                res,
                                HttpStatus.FORBIDDEN,
                                "AUTH_FORBIDDEN",
                                "Bạn không có quyền thực hiện thao tác này."
                        ))
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/v1/health",
                                "/api/v1/auth/login",
                                "/api/v1/auth/refresh",
                                "/api/v1/auth/register-workspace",
                                "/api/v1/auth/verify-email",
                                "/api/v1/auth/accept-invite",
                                "/api/v1/auth/join-request",
                                "/api/v1/profile/avatar/**"
                        ).permitAll()
                        .anyRequest().authenticated()
                );

        JwtService jwtService = jwtServiceProvider.getIfAvailable();
        UserRepository userRepository = userRepositoryProvider.getIfAvailable();
        OrganizationRepository organizationRepository = organizationRepositoryProvider.getIfAvailable();
        if (jwtService != null && userRepository != null && organizationRepository != null) {
            JwtAuthFilter jwtAuthFilter = new JwtAuthFilter(jwtService, userRepository, organizationRepository, objectMapper);
            http.addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        }

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration cfg = new CorsConfiguration();
        cfg.setAllowedOriginPatterns(List.of("http://localhost:*", "https://*.vercel.app"));
        cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cfg.setAllowedHeaders(List.of("*"));
        cfg.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cfg);
        return source;
    }

    private void writeError(HttpServletResponse response, HttpStatus status, String errorCode, String message)
            throws IOException {
        response.setStatus(status.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), ApiErrorResponse.of(status.value(), errorCode, message));
    }
}
