package com.lyncut.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class RedirectIT extends IntegrationTestBase {

    @Test
    void redirectsWith302NeverWith301() throws Exception {
        String token = createUser().token();
        String code = createLink(token, "https://example.com/target", null).shortCode();

        // 301 is cached permanently by browsers: analytics would undercount and disabling would not work.
        mvc.perform(get("/" + code))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "https://example.com/target"));
    }

    @Test
    void needsNoAuthentication() throws Exception {
        String code = createLink(createUser().token()).shortCode();
        mvc.perform(get("/" + code)).andExpect(status().isFound());
    }

    @Test
    void answers404ForAnUnknownCode() throws Exception {
        mvc.perform(get("/nosuchcode")).andExpect(status().isNotFound());
    }

    @Test
    void populatesTheCacheOnAMissAndServesFromItAfterwards() throws Exception {
        String code = createLink(createUser().token()).shortCode();

        assertThat(redis.opsForValue().get("link:" + code)).isNull();
        mvc.perform(get("/" + code)).andExpect(status().isFound());
        assertThat(redis.opsForValue().get("link:" + code)).isNotNull();
    }

    @Test
    void negativeCachesAnUnknownCode() throws Exception {
        mvc.perform(get("/ghostcode")).andExpect(status().isNotFound());

        // Without this, a bot walking random codes turns every request into a database read.
        assertThat(redis.opsForValue().get("link:ghostcode")).isNotNull();
    }

    @Test
    void stopsRedirectingImmediatelyWhenALinkIsDisabled() throws Exception {
        String token = createUser().token();
        String code = createLink(token).shortCode();

        mvc.perform(get("/" + code)).andExpect(status().isFound()); // warms the cache
        mvc.perform(jsonBody(patch("/api/links/" + code + "/status").header("Authorization", bearer(token)),
                "{\"isActive\":false}")).andExpect(status().isOk());

        // The write path must delete the cache key; relying on the TTL would keep redirecting for minutes.
        mvc.perform(get("/" + code)).andExpect(status().isNotFound());
    }

    @Test
    void servesTheNewTargetImmediatelyWhenALinkIsUpdated() throws Exception {
        String token = createUser().token();
        String code = createLink(token, "https://example.com/old", null).shortCode();

        mvc.perform(get("/" + code)).andExpect(status().isFound());
        mvc.perform(jsonBody(patch("/api/links/" + code).header("Authorization", bearer(token)),
                "{\"targetUrl\":\"https://example.com/new\"}")).andExpect(status().isOk());

        mvc.perform(get("/" + code))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "https://example.com/new"));
    }

    @Test
    void answers404ForADeletedLinkImmediately() throws Exception {
        String token = createUser().token();
        String code = createLink(token).shortCode();

        mvc.perform(get("/" + code)).andExpect(status().isFound());
        mvc.perform(delete("/api/links/" + code).header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/" + code)).andExpect(status().isNotFound());
    }

    @Test
    void doesNotShadowTheApiOrHealthRoutes() throws Exception {
        // "/{shortCode}" must never win over the literal routes.
        mvc.perform(get("/healthz")).andExpect(status().isOk());
        mvc.perform(get("/api/links")).andExpect(status().isUnauthorized()); // 401, not a 404 redirect lookup
    }

    @Test
    void publishesAVisitEventWithoutBlockingTheResponse() throws Exception {
        String code = createLink(createUser().token()).shortCode();

        mvc.perform(get("/" + code)).andExpect(status().isFound());
        mvc.perform(get("/" + code)).andExpect(status().isFound());

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(redis.opsForStream().size("link:visits")).isGreaterThanOrEqualTo(2));
    }
}
