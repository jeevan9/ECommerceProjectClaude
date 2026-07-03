package com.ecommerce.productservice.config;

import com.fasterxml.jackson.databind.Module;
import com.fasterxml.jackson.datatype.hibernate6.Hibernate6Module;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Jackson Configuration — registers Hibernate6Module globally.
 *
 * PROBLEM SOLVED:
 * Without this, Jackson throws:
 *   "No serializer found for class org.hibernate.proxy.pojo.bytebuddy.ByteBuddyInterceptor"
 * when it encounters an uninitialized Hibernate lazy proxy (e.g., @ManyToOne(LAZY) field
 * that was not JOIN FETCHed).
 *
 * HOW Hibernate6Module helps:
 * - Detects uninitialized proxies and serializes them as null (safe fallback)
 * - Prevents infinite recursion on bidirectional relationships
 * - Applies automatically to ALL ObjectMapper instances via Spring Boot auto-config
 *
 * WHY a @Bean of type Module?
 * Spring Boot auto-configuration automatically detects any bean of type
 * com.fasterxml.jackson.databind.Module and registers it into the primary ObjectMapper.
 * No manual ObjectMapper wiring needed.
 */
@Configuration
public class JacksonConfig {

    @Bean
    public Module hibernate6Module() {
        Hibernate6Module module = new Hibernate6Module();
        // Serialize uninitialized lazy proxies as null instead of throwing an error
        module.disable(Hibernate6Module.Feature.USE_TRANSIENT_ANNOTATION);
        return module;
    }
}
