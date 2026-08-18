package com.serviceeverz.apigateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Downstream services (user-service, role-service, rmo-service, ...) don't
 * re-verify the bearer token themselves - they just read X-User-Id /
 * X-User-Email / X-User-Roles off the request (see each service's
 * JwtAuthFilter). That only stays safe as long as this is the ONE place
 * those headers get set, from a token whose signature Spring Security has
 * already checked (see SecurityConfig's oauth2ResourceServer()).
 *
 * So on every request this filter:
 *   1. Strips any X-User-* headers the caller sent - otherwise a client
 *      could just set X-User-Roles: ADMIN directly and skip Keycloak
 *      entirely.
 *   2. If the request carries a validated JWT, re-derives those same three
 *      headers from its claims and sets them fresh.
 */
@Component
public class AuthHeaderRelayFilter implements GlobalFilter, Ordered {

    private static final Set<String> BUILTIN_ROLES = Set.of(
            "offline_access", "uma_authorization", "default-roles-serviceeverz"
    );

    private static final List<String> SPOOFABLE_HEADERS = List.of(
            "X-User-Id", "X-User-Email", "X-User-Roles"
    );

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .cast(JwtAuthenticationToken.class)
                .map(JwtAuthenticationToken::getToken)
                .defaultIfEmpty(NO_JWT)
                .flatMap(jwt -> {
                    ServerHttpRequest.Builder mutated = exchange.getRequest().mutate();
                    mutated.headers(h -> SPOOFABLE_HEADERS.forEach(h::remove));

                    if (jwt != NO_JWT) {
                        applyTrustedHeaders(mutated, jwt);
                    }

                    ServerWebExchange mutatedExchange =
                            exchange.mutate().request(mutated.build()).build();
                    return chain.filter(mutatedExchange);
                });
    }

    // Sentinel used instead of Optional<Jwt> so defaultIfEmpty() has a value to hand back.
    private static final Jwt NO_JWT = Jwt.withTokenValue("none")
            .header("alg", "none")
            .claim("sub", "anonymous")
            .build();

    private void applyTrustedHeaders(ServerHttpRequest.Builder mutated, Jwt jwt) {
        String email = jwt.getClaimAsString("email");
        if (email == null || email.isBlank()) {
            email = jwt.getClaimAsString("preferred_username");
        }

        // Prefer the numeric DB id if a protocol mapper has put it on the
        // token as "employeeId"; fall back to Keycloak's own user id.
        String employeeId = jwt.getClaimAsString("employeeId");
        String userId = (employeeId != null && !employeeId.isBlank()) ? employeeId : jwt.getSubject();

        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        List<String> roles = List.of();
        if (realmAccess != null && realmAccess.get("roles") instanceof List<?> rawRoles) {
            roles = rawRoles.stream()
                    .map(String::valueOf)
                    .filter(r -> !BUILTIN_ROLES.contains(r))
                    .collect(Collectors.toList());
        }

        String finalEmail = email;
        String finalUserId = userId;
        String rolesHeader = String.join(",", roles);

        mutated.headers(h -> {
            if (finalUserId != null) h.set("X-User-Id", finalUserId);
            if (finalEmail != null) h.set("X-User-Email", finalEmail);
            h.set("X-User-Roles", rolesHeader);
        });
    }

    @Override
    public int getOrder() {
        // Must run after Spring Security's own filters have populated the
        // reactive security context (that happens well before the gateway's
        // routing filters), so a low-but-not-highest order is fine here.
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}
