package com.maritimeops.organization;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
class ApiSecurity {
    private static final Set<String> USER_CLIENTS = Set.of(
            "maritime-web", "maritime-desktop", "maritime-handheld", "maritime-mobile");

    static boolean isUser(Jwt jwt) {
        return jwt.getAudience().contains("maritime-api") && jwt.getSubject() != null
                && !jwt.getSubject().isBlank() && jwt.getExpiresAt() != null
                && jwt.getClaims().get("azp") instanceof String client && USER_CLIENTS.contains(client);
    }

    private static boolean isDecisionCaller(Jwt jwt) {
        return jwt.getAudience().contains("maritime-organization-internal") && jwt.getExpiresAt() != null
                && "maritime-shipping-line".equals(jwt.getClaims().get("azp"))
                && jwt.getClaims().get("realm_access") instanceof Map<?, ?> access
                && access.get("roles") instanceof Collection<?> roles && roles.contains("ORG_AUTHORIZATION_READER");
    }

    @Bean
    @SuppressWarnings("unused") // Spring invokes this bean factory method.
    SecurityFilterChain api(HttpSecurity http) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(request -> request
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/prometheus",
                                "/scalar.html", "/openapi/organizations.yaml").permitAll()
                        .requestMatchers("/internal/v1/collaboration/decision")
                        .access((authentication, context) -> new AuthorizationDecision(
                                authentication.get().getPrincipal() instanceof Jwt jwt && isDecisionCaller(jwt)))
                        .requestMatchers("/api/v1/organizations", "/api/v1/organizations/**")
                        .access((authentication, context) -> new AuthorizationDecision(
                                authentication.get().getPrincipal() instanceof Jwt jwt && isUser(jwt)))
                        .anyRequest().denyAll())
                .oauth2ResourceServer(resource -> resource.jwt(Customizer.withDefaults()))
                .build();
    }
}
