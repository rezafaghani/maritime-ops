package com.maritimeops.profile;

import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
class ProfileSecurity {
    private static final Set<String> USER_CLIENTS = Set.of(
            "maritime-web", "maritime-desktop", "maritime-handheld", "maritime-mobile");

    @Bean
    SecurityFilterChain api(HttpSecurity http) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(request -> request
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/prometheus",
                                "/scalar.html", "/openapi/user-profiles.yaml").permitAll()
                        .requestMatchers("/api/v1/users/me", "/api/v1/users/me/preferences")
                        .access((authentication, context) -> new AuthorizationDecision(
                                authentication.get().getPrincipal() instanceof Jwt jwt
                                        && jwt.getSubject() != null && !jwt.getSubject().isBlank()
                                        && jwt.getExpiresAt() != null && userClient(jwt)))
                        .anyRequest().denyAll())
                .oauth2ResourceServer(resource -> resource.jwt(Customizer.withDefaults()))
                .build();
    }

    private static boolean userClient(Jwt jwt) {
        return jwt.getClaims().get("azp") instanceof String client && USER_CLIENTS.contains(client);
    }
}
