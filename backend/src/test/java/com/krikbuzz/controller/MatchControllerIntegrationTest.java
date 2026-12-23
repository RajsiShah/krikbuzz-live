package com.krikbuzz.controller;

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
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {"app.simulator.enabled=false", "app.commentary.enabled=false"})
class MatchControllerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;

    @Test
    void getMatchesIsPublicAndIncludesDemoMatch() throws Exception {
        mockMvc.perform(get("/api/matches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matches[0].id").value("demo"))
                .andExpect(jsonPath("$.matches[0].scoreboard").exists());
    }

    @Test
    void getBallsIsPublicValidatesSinceAndHandlesUnknownMatch() throws Exception {
        mockMvc.perform(get("/api/matches/demo/balls?since=0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balls").isArray());

        mockMvc.perform(get("/api/matches/demo/balls?since=-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mockMvc.perform(get("/api/matches/unknown-match/balls?since=0"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void simulateRequiresAdminRoleAndReturnsBallEvent() throws Exception {
        mockMvc.perform(post("/api/matches/demo/simulate"))
                .andExpect(status().isUnauthorized());

        User fan = userRepository.saveAndFlush(
                new User("sim-fan@example.com", passwordEncoder.encode("secret123"), "Fan", UserRole.FAN));
        mockMvc.perform(post("/api/matches/demo/simulate")
                        .header("Authorization", "Bearer " + jwtService.generateToken(fan)))
                .andExpect(status().isForbidden());

        User admin = userRepository.saveAndFlush(
                new User("sim-admin@example.com", passwordEncoder.encode("secret123"), "Admin", UserRole.ADMIN));
        mockMvc.perform(post("/api/matches/demo/simulate")
                        .header("Authorization", "Bearer " + jwtService.generateToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "runsOffBat": 4, "extraType": "NONE", "isWicket": false }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("ball"))
                .andExpect(jsonPath("$.matchId").value("demo"))
                .andExpect(jsonPath("$.seq").isNumber())
                .andExpect(jsonPath("$.ball.runsOffBat").value(4));
    }
}
