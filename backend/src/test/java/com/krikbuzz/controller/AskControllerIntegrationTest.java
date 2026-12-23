package com.krikbuzz.controller;

import com.krikbuzz.ai.exception.AIProviderUnavailableException;
import com.krikbuzz.ai.service.AIRouterService;
import com.krikbuzz.entity.Ball;
import com.krikbuzz.entity.ExtraType;
import com.krikbuzz.entity.Match;
import com.krikbuzz.entity.MatchStatus;
import com.krikbuzz.entity.User;
import com.krikbuzz.entity.UserRole;
import com.krikbuzz.repository.BallRepository;
import com.krikbuzz.repository.MatchRepository;
import com.krikbuzz.repository.UserRepository;
import com.krikbuzz.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.simulator.enabled=false", "app.commentary.enabled=false"})
class AskControllerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private MatchRepository matchRepository;
    @Autowired private BallRepository ballRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoBean private AIRouterService aiRouterService;

    private String matchId;
    private Match match;
    private final List<UUID> createdUserIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        matchId = "ask-test-" + UUID.randomUUID().toString().substring(0, 8);
        match = new Match();
        match.setId(matchId);
        match.setTitle("Ask Test Match");
        match.setTeamA("India");
        match.setTeamB("Australia");
        match.setStatus(MatchStatus.INNINGS_BREAK);
        match.setTotalOversLimit(20);
        match.setCurrentCycle(2);
        match.setCurrentInnings(1);
        match.setTargetRuns(15);
        match.setLastSeq(20L);
        match = matchRepository.saveAndFlush(match);

        // Cycle 1 noise (MUST NEVER leak into cycle 2!)
        saveBall(1, 1L, 1, "Old Player", "Old Bowler", 6);
        // Cycle 2 innings 1
        saveBall(2, 2L, 1, "Virat Kohli", "Mitchell Starc", 4);
        saveBall(2, 3L, 1, "Virat Kohli", "Mitchell Starc", 6);
        when(aiRouterService.generate(any(), any())).thenThrow(new AIProviderUnavailableException("offline"));
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM balls WHERE match_id = ?", matchId);
        jdbcTemplate.update("DELETE FROM matches WHERE id = ?", matchId);
        for (UUID uid : createdUserIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", uid);
        }
        createdUserIds.clear();
    }

    @Test
    void enforcesAuthValidationCycleAndInningsIsolationAndRateLimit() throws Exception {
        // 401 unauthenticated
        mockMvc.perform(post("/api/matches/" + matchId + "/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is the score?\"}"))
                .andExpect(status().isUnauthorized());

        User fan = createUser("ask-fan");
        String token = jwtService.generateToken(fan);

        // 400 blank
        mockMvc.perform(post("/api/matches/" + matchId + "/ask")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"  \"}"))
                .andExpect(status().isBadRequest());

        // 404 unknown match
        mockMvc.perform(post("/api/matches/unknown-ask/ask")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is the score?\"}"))
                .andExpect(status().isNotFound());

        // Cycle 2 Innings 1 = 10/0 in 0.2 overs with INNINGS_BREAK target note (no cycle 1 leak!)
        mockMvc.perform(post("/api/matches/" + matchId + "/ask")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is the score in innings 1?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer", containsString("10/0 in 0.2 overs")))
                .andExpect(jsonPath("$.answer", containsString("target is 15")));

        // Innings 2 has no balls yet -> exact refusal
        mockMvc.perform(post("/api/matches/" + matchId + "/ask")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is the score in 2nd innings?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("I don't have sufficient match data to answer this question."));

        // Consume remaining 7 allowed requests (total 10 in 60s), then 11th -> 429
        for (int i = 0; i < 7; i++) {
            mockMvc.perform(post("/api/matches/" + matchId + "/ask")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"question\":\"What is the score?\"}"))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(post("/api/matches/" + matchId + "/ask")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is the score?\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    private void saveBall(int cycle, long seq, int innings, String batter, String bowler, int runs) {
        Ball b = new Ball();
        b.setMatch(match);
        b.setCycleNumber(cycle);
        b.setSeq(seq);
        b.setInnings(innings);
        b.setOverNumber(1);
        b.setBallInOver(1);
        b.setBatsman(batter);
        b.setBowler(bowler);
        b.setRunsOffBat(runs);
        b.setExtraRuns(0);
        b.setExtraType(ExtraType.NONE);
        b.setWicket(false);
        b.setLegal(true);
        ballRepository.saveAndFlush(b);
    }

    private User createUser(String prefix) {
        String unique = prefix + "-" + UUID.randomUUID().toString().substring(0, 6);
        User u = userRepository.saveAndFlush(
                new User(unique + "@example.com", passwordEncoder.encode("secret123"), prefix, UserRole.FAN));
        createdUserIds.add(u.getId());
        return u;
    }
}
