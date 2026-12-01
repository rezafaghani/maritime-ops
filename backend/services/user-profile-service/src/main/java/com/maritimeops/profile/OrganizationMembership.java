package com.maritimeops.profile;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.HttpClientErrorException;

@Component
class OrganizationMembership {
    private final RestClient client;

    OrganizationMembership(RestClient.Builder builder, @Value("${maritime.organization-url}") URI base) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(1)).build());
        factory.setReadTimeout(Duration.ofSeconds(2));
        client = builder.baseUrl(base.toString()).requestFactory(factory).build();
    }

    boolean active(UUID organizationId, String accessToken) {
        try {
            return client.get().uri("/api/v1/organizations/{id}/access", organizationId)
                    .headers(headers -> headers.setBearerAuth(accessToken)).retrieve().toBodilessEntity()
                    .getStatusCode().value() == 200;
        } catch (HttpClientErrorException.NotFound denied) {
            return false;
        } catch (RestClientException unavailable) {
            throw new Unavailable();
        }
    }

    static final class Unavailable extends RuntimeException {}
}
