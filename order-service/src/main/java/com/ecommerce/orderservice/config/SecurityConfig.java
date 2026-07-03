package com.ecommerce.orderservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Security configuration for order-service.
 *
 * INTERVIEW TALKING POINT — Why permit actuator endpoints?
 * - /actuator/health is called by load balancers, Kubernetes liveness probes, and the
 *   run-all.ps1 health check script to verify the service is up.
 * - Requiring authentication on health endpoints causes spurious "NOT RESPONDING"
 *   reports even when the service is healthy.
 * - Spring Boot's default Spring Security auto-configuration redirects ALL requests
 *   (including actuator) to /login (HTTP 302) when no SecurityFilterChain is defined.
 * - Solution: define an explicit SecurityFilterChain that:
 *     1. Permits actuator endpoints without authentication
 *     2. Requires authentication for all other API endpoints
 *     3. Uses stateless sessions (JWT-based, no server-side sessions)
 *
 * NOTE: Order-service relies on the API Gateway's JWT filter for user auth.
 *       Direct calls to order-service in development are permissible without a full
 *       JWT setup here (the gateway handles auth in the full stack).
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session ->
                session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // Actuator endpoints must be publicly accessible for health checks
                .requestMatchers("/actuator/**").permitAll()
                // All other endpoints require authentication
                .anyRequest().authenticated()
            )
            // Disable form login — we use JWT tokens, not session cookies
            .formLogin(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable);

        return http.build();
    }
}
