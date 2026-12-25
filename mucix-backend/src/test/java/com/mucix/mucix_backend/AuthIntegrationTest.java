package com.mucix.mucix_backend;

import com.mucix.mucix_backend.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthIntegrationTest extends IntegrationTestSupport {

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

    @Test
    void registerLoginMeAndLogout() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(JSON)
                        .content("{\"displayName\":\"Asha\",\"email\":\"Asha@Example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.user.email").value("asha@example.com"))
                .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist());

        String login = mvc.perform(post("/api/auth/login").contentType(JSON)
                        .content("{\"email\":\"asha@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = "Bearer " + objectMapper.readTree(login).path("data").path("accessToken").asString();

        mvc.perform(get("/api/auth/me").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayName").value("Asha"));

        mvc.perform(post("/api/auth/logout").header("Authorization", token)).andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/me").header("Authorization", token)).andExpect(status().isUnauthorized());
    }

    @Test
    void duplicateEmailIsRejectedCaseInsensitively() throws Exception {
        String body = "{\"displayName\":\"Dup\",\"email\":\"dup@example.com\",\"password\":\"password123\"}";
        mvc.perform(post("/api/auth/register").contentType(JSON).content(body)).andExpect(status().isCreated());
        mvc.perform(post("/api/auth/register").contentType(JSON).content(body.replace("dup@", "DUP@")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("An account with this email already exists"));
    }

    @Test
    void validationErrorsAreReportedPerField() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(JSON)
                        .content("{\"displayName\":\"\",\"email\":\"nope\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.email").exists())
                .andExpect(jsonPath("$.data.password").exists())
                .andExpect(jsonPath("$.data.displayName").exists());
    }

    @Test
    void wrongPasswordIsUnauthorizedWithoutRevealingWhichFieldIsWrong() throws Exception {
        register("Someone");
        mvc.perform(post("/api/auth/login").contentType(JSON)
                        .content("{\"email\":\"nobody@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void protectedEndpointsRequireAValidToken() throws Exception {
        mvc.perform(get("/api/audio")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/audio").header("Authorization", "Bearer not-a-jwt")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/health")).andExpect(status().isOk());
    }

    @Test
    void profileUpdateAndPasswordChange() throws Exception {
        String token = register("Old Name");
        mvc.perform(put("/api/auth/me").header("Authorization", token).contentType(JSON)
                        .content("{\"displayName\":\"New Name\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayName").value("New Name"));
        mvc.perform(put("/api/auth/me/password").header("Authorization", token).contentType(JSON)
                        .content("{\"currentPassword\":\"wrong-one\",\"newPassword\":\"newpassword1\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/auth/me/password").header("Authorization", token).contentType(JSON)
                        .content("{\"currentPassword\":\"password123\",\"newPassword\":\"newpassword1\"}"))
                .andExpect(status().isOk());
    }
}
