package com.serviceeverz.userservice.config;
 
import com.serviceeverz.userservice.security.JwtAuthFilter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfigurationSource;  // ✅ ADD
 
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {
 
    private final JwtAuthFilter jwtAuthFilter;
 
    // ✅ ADD — CORS bean
    private final CorsConfigurationSource corsConfigurationSource;
 
    // ✅ UPDATE — constructor to include CORS
    @Autowired
    public SecurityConfig(JwtAuthFilter jwtAuthFilter,
                          CorsConfigurationSource corsConfigurationSource) {
        this.jwtAuthFilter           = jwtAuthFilter;
        this.corsConfigurationSource = corsConfigurationSource;  // ✅ ADD
    }
 
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            // ✅ ADD — CORS must be first
            .cors(cors -> cors.configurationSource(corsConfigurationSource))
 
            .csrf(AbstractHttpConfigurer::disable)
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/v1/internal/**").permitAll()
                .requestMatchers("/actuator/health").permitAll()
                // 🔒 REMOVED: "/api/v1/admin/**", "/api/v1/admin/sla/**" and
                // "/api/v1/report/**" were all permitAll() — that left every
                // admin endpoint (user management, org, password policy,
                // role features, SLA config) reachable with no login at all,
                // which defeats the whole point of routing logins through
                // Keycloak. They now require the X-User-* headers api-gateway
                // sets from a validated Keycloak token, same as every other
                // endpoint here.
                .anyRequest().authenticated()
            )
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
 
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
 