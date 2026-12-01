package com.maritimeops.shippingline;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.tracing.sampling.probability=0")
class ShippingLineIT {
    private static final String PATH = "/api/v1/shipping-lines";
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.1-alpine");
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private static final HttpResponse.BodyHandler<String> BODY = HttpResponse.BodyHandlers.ofString();

    @LocalServerPort
    private int port;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ObjectMapper json;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        POSTGRES.start();
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @AfterAll
    static void stopDatabase() {
        POSTGRES.stop();
    }

    @BeforeEach
    void clearRegistry() {
        jdbc.update("DELETE FROM shipping_line");
    }

    @Test
    void registersRetrievesPaginatesAndUpdatesLifecycle() throws Exception {
        var created = send("POST", PATH, registration("demo9"), null);
        assertThat(created.statusCode()).isEqualTo(201);
        var location = header(created, "Location");
        var firstTag = header(created, "ETag");
        var registered = json.readTree(created.body());
        assertThat(registered.path("code").asString()).isEqualTo("DEMO9");
        assertThat(registered.path("status").asString()).isEqualTo("ACTIVE");

        var fetched = send("GET", location, null, null);
        assertThat(fetched.statusCode()).isEqualTo(200);
        assertThat(json.readTree(fetched.body())).isEqualTo(registered);

        assertThat(send("POST", PATH, registration("AAA"), null).statusCode()).isEqualTo(201);
        var page = json.readTree(send("GET", PATH + "?page=1&size=1", null, null).body());
        assertThat(page.path("totalElements").asInt()).isEqualTo(2);
        assertThat(page.path("items").get(0).path("code").asString()).isEqualTo("DEMO9");

        var updated = send("PUT", location, """
                {"name":"Synthetic Line Updated","contactEmail":"operations@example.test"}
                """, firstTag);
        assertThat(updated.statusCode()).isEqualTo(200);
        assertThat(json.readTree(updated.body()).at("/profile/name").asString()).isEqualTo("Synthetic Line Updated");
        var updatedTag = header(updated, "ETag");
        assertThat(updatedTag).isNotEqualTo(firstTag);

        String statusPath = location + "/status";
        String inactive = """
                {"status":"INACTIVE"}
                """;
        assertProblem(send("PUT", statusPath, inactive, firstTag), 412);
        assertProblem(send("PUT", statusPath, inactive, null), 428);
        var deactivated = send("PUT", statusPath, inactive, updatedTag);
        assertThat(deactivated.statusCode()).isEqualTo(200);
        var inactiveTag = header(deactivated, "ETag");
        assertThat(inactiveTag).isNotEqualTo(updatedTag);
        var repeated = send("PUT", statusPath, inactive, inactiveTag);
        assertThat(repeated.statusCode()).isEqualTo(200);
        assertThat(header(repeated, "ETag")).isEqualTo(inactiveTag);
        assertThat(json.readTree(deactivated.body()).path("status").asString()).isEqualTo("INACTIVE");

        var reactivated = send("PUT", statusPath, """
                {"status":"ACTIVE"}
                """, inactiveTag);
        assertThat(reactivated.statusCode()).isEqualTo(200);
        assertThat(json.readTree(reactivated.body()).path("status").asString()).isEqualTo("ACTIVE");
    }

    @Test
    void reportsValidationMissingRecordsAndConcurrentDuplicateCodes() throws Exception {
        var invalid = send("POST", PATH, """
                {"code":"!","profile":{"name":" "}}
                """, null);
        assertProblem(invalid, 400);
        assertThat(json.readTree(invalid.body()).path("invalidFields"))
                .extracting(JsonNode::asString).containsExactly("code", "profile.name");
        assertProblem(send("GET", PATH + "?size=101", null, null), 400);
        assertProblem(send("GET", PATH + "/a4ad21f9-3752-4c65-99b7-b95800db220b", null, null), 404);

        var first = CLIENT.sendAsync(request("POST", PATH, registration("race"), null), BODY);
        var second = CLIENT.sendAsync(request("POST", PATH, registration("RACE"), null), BODY);
        var results = java.util.List.of(first.get(), second.get());
        assertThat(results).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(201, 409);
        assertProblem(results.stream().filter(result -> result.statusCode() == 409).findFirst().orElseThrow(), 409);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM shipping_line", Long.class)).isEqualTo(1);
    }

    @Test
    void servesHealthMetricsAndInteractiveOpenApiReference() throws Exception {
        assertThat(json.readTree(send("GET", "/actuator/health", null, null).body()).path("status").asString())
                .isEqualTo("UP");
        assertThat(send("GET", "/actuator/prometheus", null, null).body()).contains("jvm_memory_used_bytes");
        var contract = send("GET", "/openapi/shipping-lines.yaml", null, null);
        assertThat(contract.statusCode()).isEqualTo(200);
        assertThat(contract.body()).contains("openapi: 3.1.0", "registerShippingLine");

        var reference = send("GET", "/scalar.html", null, null);
        assertThat(reference.statusCode()).isEqualTo(200);
        assertThat(header(reference, "Content-Type")).startsWith("text/html");
        assertThat(reference.body()).contains("Scalar.createApiReference", "./openapi/shipping-lines.yaml");
    }

    private static String registration(String code) {
        return """
                {"code":"%s","profile":{"name":"Synthetic Test Line"}}
                """.formatted(code);
    }

    private HttpResponse<String> send(String method, String path, String body, String match) throws Exception {
        return CLIENT.send(request(method, path, body, match), BODY);
    }

    private HttpRequest request(String method, String path, String body, String match) {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(15));
        if (match != null) {
            builder.header("If-Match", match);
        }
        if (body != null) {
            return builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body)).build();
        }
        return builder.method(method, HttpRequest.BodyPublishers.noBody()).build();
    }

    private static String header(HttpResponse<?> response, String name) {
        return response.headers().firstValue(name).orElseThrow();
    }

    private void assertProblem(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(header(response, "Content-Type")).startsWith("application/problem+json");
        assertThat(json.readTree(response.body()).path("status").asInt()).isEqualTo(status);
    }
}
