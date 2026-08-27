package com.enterprise.llm.ingestion.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Ingestion sits behind the API gateway, which handles JWT validation. Downstream
 * services trust the X-User-ID header injected by the gateway. Without this override,
 * spring-boot-starter-security (pulled in transitively via common-library) auto-configures
 * Spring Boot's default lockdown — HTTP Basic auth against a random password generated at
 * startup — which would reject every request forwarded by the gateway. CSRF and session
 * state are disabled for a stateless REST service.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll()
                        .anyRequest().permitAll()
                )
                .build();
    }
}
