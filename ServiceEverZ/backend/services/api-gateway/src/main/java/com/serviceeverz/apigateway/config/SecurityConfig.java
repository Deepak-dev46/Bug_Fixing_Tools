package com.serviceeverz.apigateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * This is the ONLY place in the whole system that verifies a bearer token's
 * signature. Every other service (auth-service, user-service, role-service,
 * rmo-service, ...) trusts the X-User-Id / X-User-Email / X-User-Roles
 * headers this gateway injects after that verification succeeds - see
 * AuthHeaderRelayFilter. Login itself still happens on Keycloak's own hosted
 * page (Authorization Code + PKCE, browser talks to Keycloak directly), so
 * there is nothing to validate for that step; this only guards the API calls
 * that come afterwards.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    // Endpoints a user must be able to reach before they have a token at
    // all - forgot/reset password. Keep this list tight; everything else
    // requires a valid Keycloak access token.
    private static final String[] PUBLIC_PATHS = {
            "/api/v1/auth/forgot-password",
            "/api/v1/auth/verify-reset-otp",
            "/api/v1/auth/reset-password",
            "/actuator/health"
    };

    @Bean
    public SecurityWebFilterChain filterChain(ServerHttpSecurity http) {
        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(ServerHttpSecurity.CsrfSpec::disable)
            .authorizeExchange(auth -> auth
                .pathMatchers(HttpMethod.OPTIONS).permitAll()
                .pathMatchers(PUBLIC_PATHS).permitAll()
                .anyExchange().authenticated()
            )
            .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> { }));
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(List.of("*"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
