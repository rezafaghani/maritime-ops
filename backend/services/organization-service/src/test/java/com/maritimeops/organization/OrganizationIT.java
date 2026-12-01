package com.maritimeops.organization;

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
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.tracing.sampling.probability=0")
class OrganizationIT {
    private static final String PATH = "/api/v1/organizations";
    private static final String ISSUER = "https://identity.example.test/realms/maritime-ops";
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.1-alpine");
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private static RSAKey key;
    private static HttpServer jwks;

    @LocalServerPort
    private int port;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private org.springframework.jdbc.core.simple.JdbcClient jdbc;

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
        jwks.start();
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
    void rejectsMissingExpiredIncorrectlySignedAndOutOfScopeTokens() throws Exception {
        Instant future = Instant.now().plusSeconds(120);
        assertThat(send("GET", PATH, null, null).statusCode()).isEqualTo(401);
        assertThat(send("GET", "/openapi/organizations.yaml", null, null).body())
                .contains("openapi: 3.1.0", "resolveOwnMembership");
        assertThat(send("GET", "/scalar.html", null, null).body()).contains("./openapi/organizations.yaml");
        assertThat(send("GET", PATH, token("member", ISSUER, "other-api", future, key, false), null).statusCode())
                .isEqualTo(401);
        assertThat(send("GET", PATH, token("member", "https://other.example.test", "maritime-api",
                future, key, false), null).statusCode()).isEqualTo(401);
        assertThat(send("GET", PATH, token("member", ISSUER, "maritime-api",
                Instant.now().minusSeconds(120), key, false), null).statusCode()).isEqualTo(401);
        var other = new RSAKeyGenerator(2048).keyID(key.getKeyID()).generate();
        assertThat(send("GET", PATH, token("member", ISSUER, "maritime-api", future, other, false), null).statusCode())
                .isEqualTo(401);
        assertThat(send("GET", PATH, token("member", false), null).statusCode()).isEqualTo(200);
        assertThat(send("POST", PATH, token("member", false),
                Map.of("name", "Synthetic Tenant", "type", "SHIPPING_LINE")).statusCode()).isEqualTo(403);
    }

    @Test
    void restrictsInvitationsAndRevokesAccessForAlreadyIssuedTokens() throws Exception {
        String admin = token("platform", true);
        String member = token("member", false);
        String outsider = token("outsider", false);
        String harbor = register(admin, "Synthetic Harbor");
        String independent = register(admin, "Synthetic Independent");
        String organization = PATH + "/" + harbor;
        assertThat(send("GET", organization, member, null).statusCode()).isEqualTo(404);
        var invitation = send("POST", organization + "/members", admin, Map.of(
                "subject", "member", "role", "PORT_ADMIN",
                "validFrom", Instant.now().minusSeconds(60), "validUntil", Instant.now().plusSeconds(600)));
        assertThat(invitation.statusCode()).isEqualTo(201);
        String memberId = json.readTree(invitation.body()).path("id").asString();
        String membership = organization + "/members/" + memberId;
        assertThat(send("POST", membership + "/accept", outsider, null).statusCode()).isEqualTo(404);
        assertThat(send("GET", organization, member, null).statusCode()).isEqualTo(404);
        var accepted = send("POST", membership + "/accept", member, null);
        assertThat(accepted.statusCode()).isEqualTo(200);
        assertThat(json.readTree(accepted.body()).path("status").asString()).isEqualTo("ACTIVE");
        assertThat(send("GET", organization + "/access", member, null).statusCode()).isEqualTo(200);
        assertThat(send("GET", PATH, member, null).body()).contains(harbor).doesNotContain(independent);
        assertThat(send("GET", PATH + "/" + independent, member, null).statusCode()).isEqualTo(404);
        assertThat(send("GET", organization + "/members", member, null).statusCode()).isEqualTo(403);
        assertThat(send("POST", organization + "/suspend", admin, null).statusCode()).isEqualTo(200);
        assertThat(send("GET", organization + "/access", member, null).statusCode()).isEqualTo(404);
        assertThat(send("POST", organization + "/activate", admin, null).statusCode()).isEqualTo(200);
        assertThat(send("GET", organization + "/access", member, null).statusCode()).isEqualTo(200);
        assertThat(send("DELETE", membership, admin, null).statusCode()).isEqualTo(204);
        assertThat(send("GET", organization + "/access", member, null).statusCode()).isEqualTo(404);
        assertThat(send("POST", membership + "/accept", member, null).statusCode()).isEqualTo(404);
    }

    @Test
    void scopedGrantRequiresInternalCredentialsAndLiveMembership() throws Exception {
        String platform = token("platform", true);
        String owner = token("owner", false);
        String viewer = token("viewer", false);
        String outsider = token("outsider", false);
        String service = serviceToken("maritime-organization-internal", true);
        String grantor = register(platform, "Grantor");
        String recipient = register(platform, "Recipient");
        String unrelated = register(platform, "Unrelated");
        activateMember(platform, owner, grantor, "owner", "ORGANIZATION_ADMIN");
        activateMember(platform, viewer, recipient, "viewer", "CUSTOMER");
        String path = PATH + "/" + grantor + "/collaboration-grants";
        UUID resource = UUID.randomUUID();
        var grant = new java.util.HashMap<String, Object>(Map.of(
                "recipient", recipient, "resourceType", "SHIPPING_LINE", "permission", "VIEW_SHIPPING_LINE",
                "resourceId", resource, "validFrom", Instant.now().minusSeconds(10),
                "validUntil", Instant.now().plusSeconds(120)));
        assertThat(send("POST", path, platform, grant).statusCode()).isEqualTo(404);
        assertThat(send("POST", path, viewer, grant).statusCode()).isEqualTo(404);
        var escalation = new java.util.HashMap<>(grant);
        escalation.put("permission", "EDIT_SHIPPING_LINE");
        assertThat(send("POST", path, owner, escalation).statusCode()).isEqualTo(400);
        var created = send("POST", path, owner, grant);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        var row = json.readTree(created.body());
        String id = row.path("id").asString();
        assertThat(row.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(row.path("createdBy").asString()).isEqualTo("owner");
        var scope = new java.util.HashMap<String, Object>(Map.of(
                "grantor", grantor, "recipient", recipient, "permission", "VIEW_SHIPPING_LINE",
                "resourceType", "SHIPPING_LINE", "resourceId", resource));
        assertThat(decision(owner, viewer, scope).statusCode()).isEqualTo(403);
        assertThat(decision(serviceToken("maritime-api", true), viewer, scope).statusCode()).isEqualTo(403);
        assertThat(decision(serviceToken("maritime-organization-internal", false), viewer, scope).statusCode()).isEqualTo(403);
        assertThat(decision(service, "invalid", scope).statusCode()).isEqualTo(403);
        assertThat(allowed(service, viewer, scope)).isTrue();
        assertThat(allowed(service, outsider, scope)).isFalse();
        scope.put("recipient", unrelated);
        assertThat(allowed(service, viewer, scope)).isFalse();
        scope.put("recipient", recipient);
        scope.put("resourceId", UUID.randomUUID());
        assertThat(allowed(service, viewer, scope)).isFalse();
        scope.put("permission", "EDIT_SHIPPING_LINE");
        assertThat(decision(service, viewer, scope).statusCode()).isEqualTo(400);
        scope.put("permission", "VIEW_SHIPPING_LINE");
        scope.put("resourceId", resource);

        assertThat(send("POST", PATH + "/" + recipient + "/suspend", platform, null).statusCode()).isEqualTo(200);
        assertThat(allowed(service, viewer, scope)).isFalse();
        assertThat(send("POST", PATH + "/" + recipient + "/activate", platform, null).statusCode()).isEqualTo(200);
        jdbc.sql("UPDATE collaboration_grant SET valid_until = statement_timestamp() WHERE id = ?")
                .param(UUID.fromString(id)).update();
        assertThat(allowed(service, viewer, scope)).isFalse();
        assertThat(json.readTree(send("GET", path + "/" + id, owner, null).body()).path("status").asString())
                .isEqualTo("EXPIRED");

        var replacement = send("POST", path, owner, grant);
        assertThat(replacement.statusCode()).isEqualTo(201);
        String replacementId = json.readTree(replacement.body()).path("id").asString();
        try (var concurrent = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var reading = concurrent.submit(() -> decision(service, viewer, scope));
            var revoking = concurrent.submit(() -> send("DELETE", path + "/" + replacementId, owner, null));
            assertThat(reading.get().statusCode()).isEqualTo(200);
            assertThat(revoking.get().statusCode()).isEqualTo(204);
        }
        assertThat(allowed(service, viewer, scope)).isFalse();
        assertThat(json.readTree(send("GET", path + "/" + replacementId, owner, null).body())
                .path("revokedBy").asString()).isEqualTo("owner");
    }

    private void activateMember(String platform, String member, String organization, String subject, String role)
            throws Exception {
        var invitation = send("POST", PATH + "/" + organization + "/members", platform, Map.of(
                "subject", subject, "role", role, "validFrom", Instant.now().minusSeconds(60),
                "validUntil", Instant.now().plusSeconds(600)));
        assertThat(invitation.statusCode()).isEqualTo(201);
        String id = json.readTree(invitation.body()).path("id").asString();
        assertThat(send("POST", PATH + "/" + organization + "/members/" + id + "/accept", member, null)
                .statusCode()).isEqualTo(200);
    }

    private boolean allowed(String service, String actor, Object scope) throws Exception {
        var response = decision(service, actor, scope);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body()).path("allowed").asBoolean();
    }

    private HttpResponse<String> decision(String service, String actor, Object scope) throws Exception {
        return CLIENT.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/internal/v1/collaboration/decision"))
                .timeout(Duration.ofSeconds(10)).header("Authorization", "Bearer " + service)
                .header("X-Maritime-Actor-Token", actor).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(scope))).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static String serviceToken(String audience, boolean allowed) throws Exception {
        var claims = new JWTClaimsSet.Builder().subject("system").issuer(ISSUER).audience(audience)
                .expirationTime(Date.from(Instant.now().plusSeconds(120))).claim("azp", "maritime-shipping-line")
                .claim("realm_access", Map.of("roles", allowed ? List.of("ORG_AUTHORIZATION_READER") : List.of())).build();
        var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
        token.sign(new RSASSASigner(key));
        return token.serialize();
    }

    private String register(String token, String name) throws Exception {
        var response = send("POST", PATH, token, Map.of("name", name, "type", "PORT_OPERATOR"));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return json.readTree(response.body()).path("id").asString();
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

    private static String token(String subject, boolean admin) throws Exception {
        return token(subject, ISSUER, "maritime-api", Instant.now().plusSeconds(120), key, admin);
    }

    private static String token(String subject, String issuer, String audience, Instant expiry, RSAKey signingKey,
                                boolean admin) throws Exception {
        var claims = new JWTClaimsSet.Builder().subject(subject).issuer(issuer).audience(audience)
                .jwtID(UUID.randomUUID().toString()).expirationTime(Date.from(expiry))
                .claim("azp", "maritime-desktop")
                .claim("realm_access", Map.of("roles", admin ? List.of("PLATFORM_ADMIN") : List.of())).build();
        var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signingKey.getKeyID()).build(), claims);
        token.sign(new RSASSASigner(signingKey));
        return token.serialize();
    }
}
