package com.lyncut.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class LinksIT extends IntegrationTestBase {

    private static String url(String targetUrl) {
        return "{\"targetUrl\":\"" + targetUrl + "\"}";
    }

    private MockHttpServletRequestBuilder createRequest(String token, String payload) {
        return jsonBody(post("/api/links").header("Authorization", bearer(token)), payload);
    }

    // ---- create ------------------------------------------------------------------------------

    @Test
    void createsALinkWithAGeneratedCode() throws Exception {
        String token = createUser().token();
        mvc.perform(createRequest(token, url("https://example.com/a")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shortCode").value(org.hamcrest.Matchers.hasLength(7)))
                .andExpect(jsonPath("$.visitCount").value(0))
                .andExpect(jsonPath("$.isActive").value(true))
                .andExpect(jsonPath("$.userId").doesNotExist()); // not in the response and must not leak
    }

    @Test
    void acceptsACustomCode() throws Exception {
        String token = createUser().token();
        mvc.perform(createRequest(token, "{\"targetUrl\":\"https://example.com/a\",\"customCode\":\"myCode\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shortCode").value("myCode"));
    }

    @Test
    void returns409ForADuplicateCustomCode() throws Exception {
        String token = createUser().token();
        createLink(token, "https://example.com/a", "takenCode");

        // The unique constraint is the only correct arbiter: check-then-insert would race.
        mvc.perform(createRequest(token, "{\"targetUrl\":\"https://example.com/b\",\"customCode\":\"takenCode\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void rejectsAReservedCode() throws Exception {
        String token = createUser().token();
        mvc.perform(createRequest(token, "{\"targetUrl\":\"https://example.com/a\",\"customCode\":\"healthz\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsDangerousDestinationUrls() throws Exception {
        String token = createUser().token();
        for (String target : new String[] {
                "javascript:alert(1)",
                "http://169.254.169.254/latest/meta-data/",
                "http://127.0.0.1:6379/",
                "not-a-url"}) {
            mvc.perform(createRequest(token, url(target))).andExpect(status().isBadRequest());
        }
    }

    // ---- idempotency -------------------------------------------------------------------------

    @Test
    void returnsTheSameLinkForARepeatedIdempotencyKey() throws Exception {
        String token = createUser().token();
        String key = UUID.randomUUID().toString();
        String payload = url("https://example.com/idem");

        JsonNode first = body(mvc.perform(createRequest(token, payload).header("Idempotency-Key", key))
                .andExpect(status().isCreated()).andReturn());
        JsonNode second = body(mvc.perform(createRequest(token, payload).header("Idempotency-Key", key))
                .andExpect(status().isCreated()).andReturn());

        assertThat(second.get("shortCode").asText()).isEqualTo(first.get("shortCode").asText());

        mvc.perform(get("/api/links").header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void releasesTheKeyWhenTheRequestFailsSoARetryCanSucceed() throws Exception {
        String token = createUser().token();
        String key = UUID.randomUUID().toString();

        mvc.perform(createRequest(token, url("not-a-url")).header("Idempotency-Key", key))
                .andExpect(status().isBadRequest());

        // Leaving the sentinel in place would lock this key for 24 hours over a single typo.
        mvc.perform(createRequest(token, url("https://example.com/retry")).header("Idempotency-Key", key))
                .andExpect(status().isCreated());
    }

    @Test
    void scopesIdempotencyKeysPerUser() throws Exception {
        TestUser a = createUser();
        TestUser b = createUser();
        String key = UUID.randomUUID().toString();

        JsonNode first = body(mvc.perform(createRequest(a.token(), url("https://example.com/a"))
                .header("Idempotency-Key", key)).andExpect(status().isCreated()).andReturn());
        JsonNode second = body(mvc.perform(createRequest(b.token(), url("https://example.com/b"))
                .header("Idempotency-Key", key)).andExpect(status().isCreated()).andReturn());

        // An unscoped key would replay user A's response to user B.
        assertThat(second.get("shortCode").asText()).isNotEqualTo(first.get("shortCode").asText());
    }

    // ---- ownership ---------------------------------------------------------------------------

    @Test
    void listsOnlyYourOwnLinks() throws Exception {
        TestUser a = createUser();
        TestUser b = createUser();
        createLink(a.token(), "https://example.com/a", null);

        mvc.perform(get("/api/links").header("Authorization", bearer(b.token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void answers404NotForbiddenWhenAnotherUserTargetsYourLink() throws Exception {
        TestUser a = createUser();
        TestUser b = createUser();
        String code = createLink(a.token()).shortCode();

        // 403 would confirm the code exists. 404 reveals nothing.
        mvc.perform(delete("/api/links/" + code).header("Authorization", bearer(b.token())))
                .andExpect(status().isNotFound());
        // An IP literal, not a hostname: update validates the URL before the ownership check.
        mvc.perform(jsonBody(patch("/api/links/" + code).header("Authorization", bearer(b.token())),
                        url("https://8.8.8.8/evil")))
                .andExpect(status().isNotFound());
        mvc.perform(jsonBody(patch("/api/links/" + code + "/status").header("Authorization", bearer(b.token())),
                        "{\"isActive\":false}"))
                .andExpect(status().isNotFound());

        mvc.perform(get("/" + code)).andExpect(status().isFound()); // untouched
    }

    // ---- pagination --------------------------------------------------------------------------

    @Test
    void paginatesWithACursor() throws Exception {
        String token = createUser().token();
        for (int i = 0; i < 5; i++) {
            createLink(token, "https://example.com/" + i, null);
        }

        JsonNode first = body(mvc.perform(get("/api/links?limit=2").header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andReturn());
        assertThat(first.get("items")).hasSize(2);
        assertThat(first.get("nextCursor").isTextual()).isTrue();

        JsonNode second = body(mvc.perform(get("/api/links?limit=2&cursor=" + first.get("nextCursor").asText())
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andReturn());

        Set<String> ids = new HashSet<>();
        first.get("items").forEach(n -> ids.add(n.get("id").asText()));
        second.get("items").forEach(n -> ids.add(n.get("id").asText()));
        assertThat(ids).hasSize(4); // no overlap between pages
    }

    @Test
    void rejectsAnOutOfRangeLimit() throws Exception {
        String token = createUser().token();
        mvc.perform(get("/api/links?limit=500").header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/links?limit=0").header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest());
    }
}
