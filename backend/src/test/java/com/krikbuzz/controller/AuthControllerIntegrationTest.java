package com.krikbuzz.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.entity.User;
import com.krikbuzz.entity.UserRole;
import com.krikbuzz.repository.UserRepository;
import com.krikbuzz.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {"app.simulator.enabled=false", "app.commentary.enabled=false"})
class AuthControllerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    @Test
    void signupIgnoresSpoofedRoleAndReturnsFanJwt() throws Exception {
        String body = """
                {
                  "email": "newfan@example.com",
                  "password": "password123",
                  "name": "New Fan",
                  "role": "ADMIN"
                }
                """;

        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.email").value("newfan@example.com"))
                .andExpect(jsonPath("$.user.name").value("New Fan"))
                .andExpect(jsonPath("$.user.role").value("FAN"));
    }

    @Test
    void duplicateSignupReturns409() throws Exception {
        String body = """
                { "email": "dup@example.com", "password": "password123", "name": "Fan One" }
                """;
        mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CONFLICT"));
    }

    @Test
    void invalidSignupReturns400() throws Exception {
        String body = """
                { "email": "not-an-email", "password": "123", "name": "A" }
                """;
        mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }

    @Test
    void loginSucceedsAndRejectsBadPassword() throws Exception {
        String signup = """
                { "email": "loginuser@example.com", "password": "password123", "name": "Login User" }
                """;
        mockMvc.perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(signup))
                .andExpect(status().isCreated());

        String goodLogin = """
                { "email": "LOGINUSER@example.com", "password": "password123" }
                """;
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(goodLogin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.role").value("FAN"))
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        String token = json.get("token").asText();

        // Verify FAN is blocked (403) from ADMIN-only simulate route
        mockMvc.perform(post("/api/matches/demo/simulate")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));

        String badLogin = """
                { "email": "loginuser@example.com", "password": "wrongpassword" }
                """;
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badLogin))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
    }

    @Test
    void protectedEndpointRejectsMissingAndInvalidJwt() throws Exception {
        mockMvc.perform(post("/api/matches/demo/predictions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));

        mockMvc.perform(post("/api/matches/demo/predictions")
                        .header("Authorization", "Bearer invalid.token.value"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
    }

    @Test
    void adminTokenPassesAdminRoleCheckAndHealthRemainsPublic() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"));

        User admin = userRepository.saveAndFlush(
                new User("admin-test@example.com", passwordEncoder.encode("secret123"), "Admin", UserRole.ADMIN));
        String adminToken = jwtService.generateToken(admin);

        // Simulate controller now exists (Phase 4), so ADMIN succeeds with 200 OK.
        mockMvc.perform(post("/api/matches/demo/simulate")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("ball"));
    }
}
