package com.lyncut.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Real Postgres and Redis in containers (needs Docker), one pair shared by the whole run.
 * Flyway applies the same migration the app uses. Run with: mvn verify
 */
@SpringBootTest(properties = {
        "lyncut.jwt-secret=test-secret-at-least-32-characters-long!!",
        "lyncut.shutdown-drain-ms=0",
        // SSRF checks are the most security-critical code, so tests exercise them, not the dev bypass.
        "lyncut.block-private-addresses=true",
        // Raised so the suite is not throttled (every request comes from one IP);
        // the limiter itself is covered by RateLimitTest.
        "lyncut.rate-limit.auth-max=10000",
        "lyncut.rate-limit.refresh-max=10000",
        "lyncut.rate-limit.api-max=10000"
})
@AutoConfigureMockMvc
public abstract class IntegrationTestBase {

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:8-alpine").withExposedPorts(6379);

    static {
        POSTGRES.start();
        REDIS.start();
    }

    @DynamicPropertySource
    static void containerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.url", () -> "redis://" + REDIS.getHost() + ":" + REDIS.getMappedPort(6379));
    }

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected StringRedisTemplate redis;
    @Autowired protected JdbcTemplate jdbc;

    /** Truncating between tests keeps them fast and independent of order. */
    @BeforeEach
    void resetState() {
        jdbc.execute("TRUNCATE TABLE links, users RESTART IDENTITY CASCADE");
        redis.execute((RedisCallback<Object>) connection -> {
            connection.serverCommands().flushDb();
            return null;
        });
    }

    protected record TestUser(String token, String id, String email) {}

    protected record TestLink(String shortCode, String id) {}

    private int userCounter;

    protected static MockHttpServletRequestBuilder jsonBody(MockHttpServletRequestBuilder request, Object body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body.toString());
    }

    protected static String bearer(String token) {
        return "Bearer " + token;
    }

    protected JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    protected TestUser createUser() throws Exception {
        String email = "user" + (++userCounter) + "-" + System.nanoTime() + "@example.com";
        MvcResult result = mvc.perform(jsonBody(post("/api/auth/signup"),
                        "{\"name\":\"Test User\",\"email\":\"" + email + "\",\"password\":\"supersecret123\"}"))
                .andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new AssertionError("signup failed: " + result.getResponse().getContentAsString());
        }
        JsonNode body = body(result);
        return new TestUser(body.get("accessToken").asText(), body.get("user").get("id").asText(), email);
    }

    protected TestLink createLink(String token, String targetUrl, String customCode) throws Exception {
        String payload = customCode == null
                ? "{\"targetUrl\":\"" + targetUrl + "\"}"
                : "{\"targetUrl\":\"" + targetUrl + "\",\"customCode\":\"" + customCode + "\"}";
        MvcResult result = mvc.perform(jsonBody(post("/api/links").header("Authorization", bearer(token)), payload))
                .andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new AssertionError("create link failed: " + result.getResponse().getContentAsString());
        }
        JsonNode body = body(result);
        return new TestLink(body.get("shortCode").asText(), body.get("id").asText());
    }

    protected TestLink createLink(String token) throws Exception {
        return createLink(token, "https://example.com/target", null);
    }
}
