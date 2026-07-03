package com.ecommerce.userservice.security;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Spring Security Configuration.
 *
 * INTERVIEW TALKING POINT — Security Design Decisions:
 *
 * 1. Why STATELESS session?
 *    - SessionCreationPolicy.STATELESS: Spring never creates/uses HTTP session
 *    - Enables horizontal scaling — any instance handles any request
 *    - JWT replaces sessions for state management
 *
 * 2. Why BCrypt?
 *    - Adaptive: work factor (strength) can be increased as hardware improves
 *    - Built-in salt: each password produces a different hash
 *    - Intentionally slow: resists brute force attacks
 *    - Strength=12 is production-safe (strength=10 is default, 12 is recommended)
 *
 * 3. Why disable CSRF?
 *    - CSRF attacks exploit browser's automatic cookie sending
 *    - Our API uses Bearer tokens (not cookies) → CSRF is not applicable
 *    - IMPORTANT: If refresh token were in a cookie, CSRF protection would be needed
 *
 * 4. @EnableMethodSecurity:
 *    - Enables @PreAuthorize, @PostAuthorize on controller/service methods
 *    - E.g.: @PreAuthorize("hasRole('ADMIN')") for admin-only endpoints
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final UserDetailsService userDetailsService;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            // Disable CSRF — stateless JWT API
            .csrf(AbstractHttpConfigurer::disable)

            // Stateless session — no server-side session
            .sessionManagement(sm ->
                sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

            // URL authorization rules
            // NOTE: requestMatchers paths are relative to the servlet context-path (/api/v1).
            // Spring Security sees the path AFTER the context-path is stripped.
            // So use /auth/register NOT /api/v1/auth/register.
            .authorizeHttpRequests(auth -> auth
                // Public endpoints — no auth required
                .requestMatchers(HttpMethod.POST, "/auth/register").permitAll()
                .requestMatchers(HttpMethod.POST, "/auth/login").permitAll()
                .requestMatchers(HttpMethod.POST, "/auth/refresh").permitAll()
                // Actuator endpoints
                .requestMatchers("/actuator/**").permitAll()
                // OpenAPI docs
                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                // All other endpoints require authentication
                .anyRequest().authenticated()
            )

            // Add JWT filter before Spring's UsernamePasswordAuthenticationFilter
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public DaoAuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder());
        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config)
            throws Exception {
        return config.getAuthenticationManager();
    }
}
