package com.serviceeverz.rmoservice.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Reads X-User-Id, X-User-Email, X-User-Roles headers injected by api-gateway
 * once it has verified the caller's Keycloak-issued access token (see
 * api-gateway's AuthHeaderRelayFilter). This service does not itself talk to
 * Keycloak or re-validate any token - it only runs behind the gateway, so
 * these headers can be trusted here the same way the other internal services
 * (user-service, role-service) already do.
 *
 * NOTE: this used to parse a Bearer token locally with a hardcoded HMAC
 * secret (the old auth-service JWT scheme). That secret was never rotated
 * per-environment and, more importantly, auth-service stopped issuing that
 * kind of token once Keycloak took over login - so that code path could
 * never succeed against a real request and was dropped.
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain)
            throws ServletException, IOException {

        String userId   = request.getHeader("X-User-Id");
        String email     = request.getHeader("X-User-Email");
        String rolesHdr  = request.getHeader("X-User-Roles");

        if (email != null && !email.isBlank()) {
            List<SimpleGrantedAuthority> authorities = Collections.emptyList();
            if (rolesHdr != null && !rolesHdr.isBlank()) {
                authorities = Arrays.stream(rolesHdr.split(","))
                        .map(String::trim)
                        .map(SimpleGrantedAuthority::new)
                        .collect(Collectors.toList());
            }

            UsernamePasswordAuthenticationToken auth =
                    new UsernamePasswordAuthenticationToken(email, null, authorities);
            SecurityContextHolder.getContext().setAuthentication(auth);

            if (userId != null && !userId.isBlank()) {
                try {
                    request.setAttribute("userId", Long.parseLong(userId));
                } catch (NumberFormatException ignored) {
                    // Keycloak's own user id (sub) is a UUID, not numeric, until
                    // a custom "employeeId" claim/protocol mapper is added.
                }
            }
        }

        chain.doFilter(request, response);
    }
}
