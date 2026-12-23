package com.krikbuzz.controller;

import com.krikbuzz.ai.dto.AIResponse;
import com.krikbuzz.ai.exception.AIProviderUnavailableException;
import com.krikbuzz.ai.service.AIRouterService;
import com.krikbuzz.entity.Match;
import com.krikbuzz.entity.MatchStatus;
import com.krikbuzz.entity.User;
import com.krikbuzz.entity.UserRole;
import com.krikbuzz.repository.ChatMessageRepository;
import com.krikbuzz.repository.MatchRepository;
import com.krikbuzz.repository.UserRepository;
import com.krikbuzz.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.simulator.enabled=false", "app.commentary.enabled=false"})
class ChatControllerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private MatchRepository matchRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private ChatMessageRepository chatMessageRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoBean private AIRouterService aiRouterService;

    private String matchId;
    private final List<UUID> createdUserIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        matchId = "chat-test-" + UUID.randomUUID().toString().substring(0, 8);
        Match m = new Match();
        m.setId(matchId);
        m.setTitle("Chat Test Match");
        m.setTeamA("India");
        m.setTeamB("Australia");
        m.setStatus(MatchStatus.LIVE);
        m.setTotalOversLimit(20);
        m.setCurrentCycle(1);
        m.setCurrentInnings(1);
        m.setLastSeq(0L);
        matchRepository.saveAndFlush(m);
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM chat_messages WHERE match_id = ?", matchId);
        jdbcTemplate.update("DELETE FROM matches WHERE id = ?", matchId);
        for (UUID uid : createdUserIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", uid);
        }
        createdUserIds.clear();
    }

    @Test
    void handlesAuthValidationApprovedPersistAndHistoryPrivacy() throws Exception {
        // Unauthenticated -> 401
        mockMvc.perform(post("/api/matches/" + matchId + "/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"hello\"}"))
                .andExpect(status().isUnauthorized());

        User fan = createUser("chat-fan");
        String token = jwtService.generateToken(fan);

        // Blank text -> 400
        mockMvc.perform(post("/api/matches/" + matchId + "/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"   \"}"))
                .andExpect(status().isBadRequest());

        // Unknown match -> 404
        mockMvc.perform(post("/api/matches/does-not-exist/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"hello\"}"))
                .andExpect(status().isNotFound());

        // Approved messages -> 201 + persisted + returned chronologically by public GET
        when(aiRouterService.generate(any(), any()))
                .thenReturn(new AIResponse("GEMINI", "{\"allowed\": true}", 20L));

        mockMvc.perform(post("/api/matches/" + matchId + "/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"First message!\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.text").value("First message!"))
                .andExpect(jsonPath("$.userName").value("chat-fan"))
                .andExpect(content().string(not(containsString("@example.com"))));

        mockMvc.perform(post("/api/matches/" + matchId + "/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"What a six!\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/matches/" + matchId + "/chat?limit=10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[0].text").value("First message!"))
                .andExpect(jsonPath("$.messages[1].text").value("What a six!"))
                .andExpect(content().string(not(containsString("@example.com"))));
    }

    @Test
    void rejectsAbusiveAndFailClosedMessagesWithoutPersisting() throws Exception {
        User fan = createUser("mod-fan");
        String token = jwtService.generateToken(fan);

        // Profanity pre-filter -> 422
        mockMvc.perform(post("/api/matches/" + matchId + "/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"You are an idiot\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("MODERATION_REJECTED"));

        // AI rejection -> 422
        when(aiRouterService.generate(any(), any()))
                .thenReturn(new AIResponse("GEMINI", "{\"allowed\": false, \"reason\": \"abuse\"}", 15L));
        mockMvc.perform(post("/api/matches/" + matchId + "/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Some subtle harassment\"}"))
                .andExpect(status().isUnprocessableEntity());

        // AI outage -> 503 fail-closed
        when(aiRouterService.generate(any(), any()))
                .thenThrow(new AIProviderUnavailableException("all down"));
        mockMvc.perform(post("/api/matches/" + matchId + "/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Normal cheering\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("MODERATION_UNAVAILABLE"));

        // Confirm ZERO messages were persisted
        assertThat(chatMessageRepository.findByMatchIdOrderByCreatedAtDesc(matchId, PageRequest.of(0, 10)))
                .isEmpty();
    }

    @Test
    void enforcesFiveMessagesPerTenSecondsRateLimit() throws Exception {
        User fan = createUser("spam-fan");
        String token = jwtService.generateToken(fan);
        when(aiRouterService.generate(any(), any()))
                .thenReturn(new AIResponse("GEMINI", "{\"allowed\": true}", 10L));

        for (int i = 1; i <= 5; i++) {
            mockMvc.perform(post("/api/matches/" + matchId + "/chat")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"text\":\"Msg " + i + "\"}"))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(post("/api/matches/" + matchId + "/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Msg 6\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.error").value("RATE_LIMITED"));
    }

    private User createUser(String prefix) {
        String unique = prefix + "-" + UUID.randomUUID().toString().substring(0, 6);
        User u = userRepository.saveAndFlush(
                new User(unique + "@example.com", passwordEncoder.encode("secret123"), prefix, UserRole.FAN));
        createdUserIds.add(u.getId());
        return u;
    }
}
