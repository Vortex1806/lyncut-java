package com.lyncut.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

class AuthIT extends IntegrationTestBase {

    private static String signup(String name, String email, String password) {
        return "{\"name\":\"" + name + "\",\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    private static String login(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    private static String refreshBody(String token) {
        return "{\"refreshToken\":\"" + token + "\"}";
    }

    // ---- signup ------------------------------------------------------------------------------

    @Test
    void signupCreatesAUserAndReturnsTokens() throws Exception {
        mvc.perform(jsonBody(post("/api/auth/signup"), signup("Shubh", "a@example.com", "supersecret123")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.email").value("a@example.com"))
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.refreshToken").isString());
    }

    @Test
    void signupNeverReturnsThePasswordHash() throws Exception {
        String response = mvc.perform(jsonBody(post("/api/auth/signup"),
                        signup("Shubh", "b@example.com", "supersecret123")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        assertThat(response).doesNotContain("passwordHash").doesNotContain("argon2");
    }

    @Test
    void signupLowercasesAndTrimsTheEmail() throws Exception {
        mvc.perform(jsonBody(post("/api/auth/signup"),
                        signup("Shubh", "  MiXeD@Example.COM  ", "supersecret123")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.email").value("mixed@example.com"));
    }

    @Test
    void signupRejectsADuplicateEmailWith409() throws Exception {
        String body = signup("Shubh", "dupe@example.com", "supersecret123");
        mvc.perform(jsonBody(post("/api/auth/signup"), body)).andExpect(status().isCreated());
        mvc.perform(jsonBody(post("/api/auth/signup"), body)).andExpect(status().isConflict());
    }

    @Test
    void signupRejectsAShortPasswordAndAMalformedEmailWith400() throws Exception {
        mvc.perform(jsonBody(post("/api/auth/signup"), signup("S", "c@example.com", "short")))
                .andExpect(status().isBadRequest());
        mvc.perform(jsonBody(post("/api/auth/signup"), signup("S", "not-an-email", "supersecret123")))
                .andExpect(status().isBadRequest());
    }

    // ---- login -------------------------------------------------------------------------------

    @Test
    void loginReturnsTokensForCorrectCredentials() throws Exception {
        TestUser user = createUser();
        mvc.perform(jsonBody(post("/api/auth/login"), login(user.email(), "supersecret123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString());
    }

    @Test
    void loginGivesTheSameResponseForAWrongPasswordAndAnUnknownUser() throws Exception {
        TestUser user = createUser();

        String wrongPassword = mvc.perform(jsonBody(post("/api/auth/login"), login(user.email(), "wrongpassword")))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String unknownUser = mvc.perform(jsonBody(post("/api/auth/login"),
                        login("nobody@example.com", "supersecret123")))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        // Differing status codes or messages would be a user-enumeration oracle.
        assertThat(wrongPassword).isEqualTo(unknownUser);
    }

    // ---- refresh / logout --------------------------------------------------------------------

    @Test
    void refreshRotatesTheTokenAndInvalidatesTheOldOne() throws Exception {
        TestUser user = createUser();
        String first = body(mvc.perform(jsonBody(post("/api/auth/login"), login(user.email(), "supersecret123")))
                .andExpect(status().isOk()).andReturn()).get("refreshToken").asText();

        String second = body(mvc.perform(jsonBody(post("/api/auth/refresh"), refreshBody(first)))
                .andExpect(status().isOk()).andReturn()).get("refreshToken").asText();

        assertThat(second).isNotEqualTo(first);

        // Rotation means the old token is dead, which is what makes a stolen one time-limited.
        mvc.perform(jsonBody(post("/api/auth/refresh"), refreshBody(first))).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutMakesTheRefreshTokenUnusable() throws Exception {
        TestUser user = createUser();
        String token = body(mvc.perform(jsonBody(post("/api/auth/login"), login(user.email(), "supersecret123")))
                .andExpect(status().isOk()).andReturn()).get("refreshToken").asText();

        mvc.perform(jsonBody(post("/api/auth/logout"), refreshBody(token))).andExpect(status().isNoContent());
        mvc.perform(jsonBody(post("/api/auth/refresh"), refreshBody(token))).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshRejectsAnUnknownToken() throws Exception {
        mvc.perform(jsonBody(post("/api/auth/refresh"), refreshBody("nope-not-a-real-token")))
                .andExpect(status().isUnauthorized());
    }

    // ---- protected routes --------------------------------------------------------------------

    @Test
    void protectedRoutesRejectMissingMalformedAndTamperedTokens() throws Exception {
        mvc.perform(get("/api/links")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/links").header("Authorization", "Token abc")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/links").header("Authorization", "Bearer ")).andExpect(status().isUnauthorized());

        String token = createUser().token();
        String tampered = token.substring(0, token.length() - 4) + "AAAA";
        mvc.perform(get("/api/links").header("Authorization", bearer(tampered))).andExpect(status().isUnauthorized());
    }
}
