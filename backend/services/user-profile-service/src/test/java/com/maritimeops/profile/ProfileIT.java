package com.maritimeops.profile;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.tracing.sampling.probability=0")
class ProfileIT {
    private static final String PATH = "/api/v1/users/me";
    private static final String ISSUER = "https://identity.example.test/realms/maritime-ops";
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.1-alpine");
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private static final UUID ORGANIZATION = UUID.randomUUID();
    private static final java.util.concurrent.atomic.AtomicInteger MEMBERSHIP_STATUS = new java.util.concurrent.atomic.AtomicInteger(200);
    private static RSAKey key;
    private static HttpServer jwks;

    @LocalServerPort
    private int port;
    @Autowired
    private ObjectMapper json;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        POSTGRES.start();
        key = new RSAKeyGenerator(2048).keyID("test").generate();
        jwks = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        jwks.createContext("/jwks", exchange -> {
            try (exchange) {
                byte[] body = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        jwks.createContext("/api/v1/organizations/" + ORGANIZATION + "/access", exchange -> {
            try (exchange) {
                int status = exchange.getRequestHeaders().getFirst("Authorization") == null
                        ? 401 : MEMBERSHIP_STATUS.get();
                exchange.sendResponseHeaders(status, -1);
            }
        });
        jwks.start();
        registry.add("maritime.organization-url", () -> "http://127.0.0.1:" + jwks.getAddress().getPort());
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> ISSUER);
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> "http://127.0.0.1:" + jwks.getAddress().getPort() + "/jwks");
    }

    @AfterAll
    static void cleanup() {
        if (jwks != null) {
            jwks.stop(0);
        }
        POSTGRES.stop();
    }

    @Test
    void concurrentProvisioningIsRetryableAndOwnershipComesFromTheToken() throws Exception {
        String alice = token("alice", "maritime-desktop");
        String bob = token("bob", "maritime-desktop");
        var request = Map.of("displayName", "Synthetic Alice", "active", true);
        assertThat(send("GET", PATH, null, null).statusCode()).isEqualTo(401);
        assertThat(send("GET", PATH, token("service", "maritime-service-dev"), null).statusCode()).isEqualTo(403);
        assertThat(send("GET", PATH, alice, null).statusCode()).isEqualTo(404);
        try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> send("PUT", PATH, alice, request));
            var second = executor.submit(() -> send("PUT", PATH, alice, request));
            assertThat(first.get().statusCode()).isEqualTo(200);
            assertThat(second.get().body()).isEqualTo(first.get().body());
        }
        assertThat(send("GET", PATH, bob, null).statusCode()).isEqualTo(404);
        assertThat(send("PUT", PATH, alice, Map.of("displayName", "Different", "active", true)).statusCode())
                .isEqualTo(409);
        var lifecycle = send("PUT", PATH, alice, Map.of("displayName", "Synthetic Alice", "active", false, "version", 0));
        assertThat(lifecycle.statusCode()).isEqualTo(200);
        assertThat(json.readTree(lifecycle.body()).path("active").asBoolean()).isFalse();
        assertThat(send("GET", PATH + "/preferences", alice, null).statusCode()).isEqualTo(404);
        assertThat(send("PUT", PATH, alice, Map.of("displayName", "Synthetic Alice", "active", true, "version", 1))
                .statusCode()).isEqualTo(200);
    }

    @Test
    void resolvesMembershipWhenSavingAndReadingAndFailsClosedOnOutage() throws Exception {
        String user = token("preferences", "maritime-desktop");
        assertThat(send("PUT", PATH, user, Map.of("displayName", "Synthetic Preferences", "active", true))
                .statusCode()).isEqualTo(200);
        var preference = Map.of("language", "DA-dk", "timeZone", "Europe/Copenhagen", "theme", "DARK",
                "notificationsEnabled", true, "version", 0, "defaultOrganization", ORGANIZATION);
        String url = PATH + "/preferences";
        MEMBERSHIP_STATUS.set(404);
        assertThat(send("PUT", url, user, preference).statusCode()).isEqualTo(403);
        MEMBERSHIP_STATUS.set(503);
        assertThat(send("PUT", url, user, preference).statusCode()).isEqualTo(503);
        MEMBERSHIP_STATUS.set(200);
        var response = send("PUT", url, user, preference);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(json.readTree(response.body()).path("language").asString()).isEqualTo("da-DK");
        assertThat(json.readTree(response.body()).path("defaultOrganization").asString()).isEqualTo(ORGANIZATION.toString());
        assertThat(send("PUT", url, user, preference).statusCode()).isEqualTo(409);
        MEMBERSHIP_STATUS.set(503);
        assertThat(send("GET", url, user, null).statusCode()).isEqualTo(503);
        MEMBERSHIP_STATUS.set(404);
        assertThat(json.readTree(send("GET", url, user, null).body()).path("defaultOrganization").isNull()).isTrue();
    }

    private HttpResponse<String> send(String method, String path, String token, Object body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        return CLIENT.send(request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static String token(String subject, String client) throws Exception {
        return token(subject, ISSUER, "maritime-api", Instant.now().plusSeconds(120), key, client);
    }

    private static String token(String subject, String issuer, String audience, Instant expiry, RSAKey signingKey,
                                String client) throws Exception {
        var claims = new JWTClaimsSet.Builder().subject(subject).issuer(issuer).audience(audience)
                .jwtID(UUID.randomUUID().toString()).expirationTime(Date.from(expiry))
                .claim("azp", client).build();
        var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signingKey.getKeyID()).build(), claims);
        token.sign(new RSASSASigner(signingKey));
        return token.serialize();
    }
}
