package com.lyncut.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Exercises the limiter and its interceptor on a throwaway controller with a low limit. */
class RateLimitTest {

    @RestController
    static class Probe {
        @GetMapping("/limited")
        String ok() {
            return "{\"ok\":true}";
        }
    }

    private static MockMvc mvc(int limit) {
        return MockMvcBuilders.standaloneSetup(new Probe())
                .addInterceptors(new RateLimitInterceptor(
                        new FixedWindowRateLimiter(limit, 60_000), RateLimitInterceptor::byUserOrIp))
                .build();
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder from(String ip) {
        return get("/limited").header("X-Forwarded-For", ip);
    }

    @Test
    void allowsUpToTheLimitThenReturns429() throws Exception {
        MockMvc mvc = mvc(3);
        for (int i = 0; i < 3; i++) {
            mvc.perform(from("203.0.113.10")).andExpect(status().isOk());
        }
        mvc.perform(from("203.0.113.10")).andExpect(status().isTooManyRequests());
    }

    @Test
    void returnsTheSameJsonErrorShapeAsTheRestOfTheApi() throws Exception {
        MockMvc mvc = mvc(1);
        mvc.perform(from("203.0.113.11")).andExpect(status().isOk());
        mvc.perform(from("203.0.113.11"))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().json(
                        "{\"error\":\"TOO_MANY_REQUESTS\",\"message\":\"Too many requests. Please try again later.\"}"));
    }

    @Test
    void countsPerClientNotGlobally() throws Exception {
        MockMvc mvc = mvc(1);
        mvc.perform(from("203.0.113.20")).andExpect(status().isOk());
        mvc.perform(from("203.0.113.20")).andExpect(status().isTooManyRequests());
        mvc.perform(from("203.0.113.21")).andExpect(status().isOk()); // a different client keeps its allowance
    }

    @Test
    void collapsesAnIpv6SlashFiftySixBlockToOneKey() throws Exception {
        MockMvc mvc = mvc(1);
        mvc.perform(from("2001:db8:85a3:8d3:1319:8a2e:370:7348")).andExpect(status().isOk());
        // Varying only the low bits must not hand out a fresh allowance.
        mvc.perform(from("2001:db8:85a3:8d3:ffff:ffff:ffff:ffff")).andExpect(status().isTooManyRequests());
    }

    @Test
    void advertisesTheStandardRateLimitHeader() throws Exception {
        mvc(5).perform(from("203.0.113.30"))
                .andExpect(status().isOk())
                .andExpect(header().string("RateLimit", org.hamcrest.Matchers.containsString("limit=5")));
    }

    @Test
    void theWindowResets() {
        AtomicLong now = new AtomicLong(0);
        FixedWindowRateLimiter limiter = new FixedWindowRateLimiter(1, 60_000, now::get);

        assertThat(limiter.hit("k").allowed()).isTrue();
        assertThat(limiter.hit("k").allowed()).isFalse();
        now.set(60_001);
        assertThat(limiter.hit("k").allowed()).isTrue();
    }
}
