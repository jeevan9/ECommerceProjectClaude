package com.ecommerce.productservice.security;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Spring Security Configuration for the Product Service (Resource Server).
 *
 * INTERVIEW TALKING POINTS:
 *
 * 1. Resource Server pattern:
 *    - No login/logout endpoints — authentication is handled by user-service
 *    - This service only validates JWTs issued by the user-service
 *    - Public reads (browse catalog) are allowed without authentication
 *    - Writes (create/update/delete) require ADMIN or SELLER role via @PreAuthorize
 *
 * 2. Why STATELESS session?
 *    - SessionCreationPolicy.STATELESS: Spring never creates/uses HTTP session
 *    - Enables horizontal scaling — any instance handles any request
 *    - JWT replaces sessions for state management
 *
 * 3. Why disable CSRF?
 *    - CSRF attacks exploit browser's automatic cookie sending
 *    - Our API uses Bearer tokens (not cookies) → CSRF is not applicable
 *
 * 4. @EnableMethodSecurity enables @PreAuthorize on controller methods for
 *    fine-grained role checks (ADMIN, SELLER) on write operations.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            // Disable CSRF — stateless JWT API
            .csrf(AbstractHttpConfigurer::disable)

            // Stateless session — no server-side session
            .sessionManagement(sm ->
                sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

            // URL authorization rules
            .authorizeHttpRequests(auth -> auth
                // Public read endpoints — product browsing requires no login
                .requestMatchers(HttpMethod.GET, "/products/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/categories/**").permitAll()
                // Actuator endpoints — open for Prometheus/health checks
                .requestMatchers("/actuator/**").permitAll()
                // OpenAPI docs
                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                // All write/delete operations require authentication (roles enforced via @PreAuthorize)
                .anyRequest().authenticated()
            )

            // Add JWT filter before Spring's UsernamePasswordAuthenticationFilter
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
