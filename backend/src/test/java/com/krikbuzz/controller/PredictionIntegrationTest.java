package com.krikbuzz.controller;

import com.krikbuzz.dto.SimulateDeliveryRequest;
import com.krikbuzz.entity.Ball;
import com.krikbuzz.entity.ExtraType;
import com.krikbuzz.entity.Match;
import com.krikbuzz.entity.MatchStatus;
import com.krikbuzz.entity.Prediction;
import com.krikbuzz.entity.PredictionBucket;
import com.krikbuzz.entity.User;
import com.krikbuzz.entity.UserMatchScore;
import com.krikbuzz.entity.UserMatchScoreId;
import com.krikbuzz.entity.UserRole;
import com.krikbuzz.repository.BallRepository;
import com.krikbuzz.repository.MatchRepository;
import com.krikbuzz.repository.PredictionRepository;
import com.krikbuzz.repository.UserMatchScoreRepository;
import com.krikbuzz.repository.UserRepository;
import com.krikbuzz.security.JwtService;
import com.krikbuzz.service.BallService;
import com.krikbuzz.service.PredictionScoringService;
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
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.simulator.enabled=false", "app.commentary.enabled=false"})
class PredictionIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private MatchRepository matchRepository;
    @Autowired private BallRepository ballRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PredictionRepository predictionRepository;
    @Autowired private UserMatchScoreRepository scoreRepository;
    @Autowired private BallService ballService;
    @Autowired private PredictionScoringService scoringService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbcTemplate;

    private String matchId;
    private String match2Id;
    private final List<UUID> createdUserIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        matchId = "pred-m1-" + suffix;
        match2Id = "pred-m2-" + suffix;
        createMatch(matchId, MatchStatus.LIVE, 1, 1);
        createMatch(match2Id, MatchStatus.LIVE, 1, 1);
    }

    @AfterEach
    void tearDown() {
        for (String id : List.of(matchId, match2Id)) {
            jdbcTemplate.update("DELETE FROM predictions WHERE match_id = ?", id);
            jdbcTemplate.update("DELETE FROM user_match_scores WHERE match_id = ?", id);
            jdbcTemplate.update("DELETE FROM balls WHERE match_id = ?", id);
            jdbcTemplate.update("DELETE FROM matches WHERE id = ?", id);
        }
        for (UUID uid : createdUserIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", uid);
        }
        createdUserIds.clear();
    }

    @Test
    void enforcesAuthRoleValidationDuplicatesAndMatchState() throws Exception {
        User fan = createUser("fan-auth", UserRole.FAN);
        User admin = createUser("admin-auth", UserRole.ADMIN);
        String fanToken = jwtService.generateToken(fan);
        String adminToken = jwtService.generateToken(admin);

        // Unauthenticated -> 401
        mockMvc.perform(post("/api/matches/" + matchId + "/predictions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "innings": 1, "over": 1, "bucket": "6-10" }
                                """))
                .andExpect(status().isUnauthorized());

        // ADMIN -> 403
        mockMvc.perform(post("/api/matches/" + matchId + "/predictions")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "innings": 1, "over": 1, "bucket": "6-10" }
                                """))
                .andExpect(status().isForbidden());

        // Invalid bucket -> 400
        mockMvc.perform(post("/api/matches/" + matchId + "/predictions")
                        .header("Authorization", "Bearer " + fanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "innings": 1, "over": 1, "bucket": "99+" }
                                """))
                .andExpect(status().isBadRequest());

        // Invalid over -> 400
        mockMvc.perform(post("/api/matches/" + matchId + "/predictions")
                        .header("Authorization", "Bearer " + fanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "innings": 1, "over": 25, "bucket": "6-10" }
                                """))
                .andExpect(status().isBadRequest());

        // Future innings -> 409
        mockMvc.perform(post("/api/matches/" + matchId + "/predictions")
                        .header("Authorization", "Bearer " + fanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "innings": 2, "over": 1, "bucket": "6-10" }
                                """))
                .andExpect(status().isConflict());

        // Valid FAN submission -> 201
        mockMvc.perform(post("/api/matches/" + matchId + "/predictions")
                        .header("Authorization", "Bearer " + fanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "innings": 1, "over": 1, "bucket": "6-10" }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bucket").value("6-10"))
                .andExpect(jsonPath("$.scored").value(false));

        // Duplicate -> 409
        mockMvc.perform(post("/api/matches/" + matchId + "/predictions")
                        .header("Authorization", "Bearer " + fanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "innings": 1, "over": 1, "bucket": "0-5" }
                                """))
                .andExpect(status().isConflict());

        // Match completed -> 409
        Match m = matchRepository.findById(matchId).orElseThrow();
        m.setStatus(MatchStatus.COMPLETED);
        matchRepository.saveAndFlush(m);

        mockMvc.perform(post("/api/matches/" + matchId + "/predictions")
                        .header("Authorization", "Bearer " + fanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "innings": 1, "over": 2, "bucket": "0-5" }
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void rejectsPredictionAfterFirstWideOrNoBallDelivery() throws Exception {
        User fan = createUser("fan-illegal", UserRole.FAN);
        String fanToken = jwtService.generateToken(fan);

        // First delivery of over 1 is a WIDE (still 0 legal balls!)
        ballService.simulateManualDelivery(matchId,
                new SimulateDeliveryRequest(0, 1, ExtraType.WIDE, false, null, "Batter", "Bowler"));

        mockMvc.perform(post("/api/matches/" + matchId + "/predictions")
                        .header("Authorization", "Bearer " + fanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "innings": 1, "over": 1, "bucket": "6-10" }
                                """))
                .andExpect(status().isConflict());

        // On match2, first delivery of over 1 is a NO_BALL
        ballService.simulateManualDelivery(match2Id,
                new SimulateDeliveryRequest(0, 1, ExtraType.NO_BALL, false, null, "Batter", "Bowler"));

        mockMvc.perform(post("/api/matches/" + match2Id + "/predictions")
                        .header("Authorization", "Bearer " + fanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "innings": 1, "over": 1, "bucket": "6-10" }
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void scoresExactlyOnceWithExtrasConcurrencyAndLeaderboardPrivacy() throws Exception {
        User exactFan = createUser("exact-fan", UserRole.FAN);
        User adjFan = createUser("adj-fan", UserRole.FAN);
        User oppFan = createUser("opp-fan", UserRole.FAN);

        // Predictions for over 1 (actual will be 8 runs -> bucket 6-10):
        // exactFan predicts 6-10 (10 pts), adjFan predicts 0-5 (3 pts), oppFan predicts 11+ (0 pts)
        submitAs(exactFan, matchId, 1, 1, "6-10");
        submitAs(adjFan, matchId, 1, 1, "0-5");
        submitAs(oppFan, matchId, 1, 1, "11+");

        // Bowl 5 legal singles (5 runs) + 1 WIDE (1 run) -> NOT complete yet
        for (int i = 0; i < 5; i++) {
            ballService.simulateManualDelivery(matchId,
                    new SimulateDeliveryRequest(1, 0, ExtraType.NONE, false, null, "Batter", "Bowler"));
        }
        ballService.simulateManualDelivery(matchId,
                new SimulateDeliveryRequest(0, 1, ExtraType.WIDE, false, null, "Batter", "Bowler"));

        // Must remain unscored after 5 legal balls + wide
        assertThat(predictionRepository
                .findByMatchIdAndCycleNumberAndInningsAndOverNumberAndScoredFalse(matchId, 1, 1, 1))
                .hasSize(3);

        // 6th legal ball: 2 leg-byes -> total over runs = 5 + 1 + 2 = 8 (bucket 6-10) -> auto-scored AFTER_COMMIT!
        ballService.simulateManualDelivery(matchId,
                new SimulateDeliveryRequest(0, 2, ExtraType.LEG_BYE, false, null, "Batter", "Bowler"));

        // Trigger duplicate & concurrent scoring attempts -> must award ZERO extra points
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            futures.add(pool.submit(() -> {
                gate.await();
                return scoringService.scoreCompletedOver(matchId, 1, 1, 1);
            }));
        }
        gate.countDown();
        int extraScored = 0;
        for (Future<Integer> f : futures) {
            extraScored += f.get();
        }
        pool.shutdown();
        assertThat(extraScored).isZero();

        UserMatchScore exactScore = scoreRepository.findById(new UserMatchScoreId(matchId, exactFan.getId())).orElseThrow();
        assertThat(exactScore.getTotalPoints()).isEqualTo(10);
        assertThat(exactScore.getExactHits()).isEqualTo(1);
        assertThat(exactScore.getPredictionsScored()).isEqualTo(1);

        // Also score exactFan on match2 (3 pts) to verify global aggregation without double counting,
        // and oppFan predicts 11+ against actual 3 runs (0-5) -> 0 pts (opposite bucket).
        submitAs(exactFan, match2Id, 1, 1, "0-5");
        submitAs(oppFan, match2Id, 1, 1, "11+");
        for (int i = 0; i < 3; i++) {
            ballService.simulateManualDelivery(match2Id,
                    new SimulateDeliveryRequest(1, 0, ExtraType.NONE, false, null, "Batter", "Bowler"));
            ballService.simulateManualDelivery(match2Id,
                    new SimulateDeliveryRequest(0, 0, ExtraType.NONE, false, null, "Batter", "Bowler"));
        }

        // Verify match leaderboard (public) + privacy (no email/passwordHash)
        // Actual runs on match1 over 1 = 8 (bucket 6-10):
        //   exactFan (6-10) = 10 pts (exact), adjFan (0-5) = 3 pts (adjacent), oppFan (11+) = 3 pts (adjacent)
        mockMvc.perform(get("/api/matches/" + matchId + "/leaderboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.leaderboard[0].name").value("exact-fan"))
                .andExpect(jsonPath("$.leaderboard[0].totalPoints").value(10))
                .andExpect(jsonPath("$.leaderboard[0].exactHits").value(1))
                .andExpect(jsonPath("$.leaderboard[0].accuracyPct").value(100.0))
                .andExpect(jsonPath("$.leaderboard[1].totalPoints").value(3))
                .andExpect(jsonPath("$.leaderboard[1].adjacentHits").value(1))
                .andExpect(jsonPath("$.leaderboard[1].accuracyPct").value(0.0))
                .andExpect(jsonPath("$.leaderboard[2].totalPoints").value(3))
                .andExpect(content().string(not(containsString("@example.com"))))
                .andExpect(content().string(not(containsString("passwordHash"))));

        // Verify 0-point opposite bucket on match2 (oppFan predicted 11+, actual 3 -> 0 pts)
        mockMvc.perform(get("/api/matches/" + match2Id + "/leaderboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.leaderboard[?(@.name=='opp-fan')].totalPoints").value(org.hamcrest.Matchers.contains(0)));

        // Alias /api/leaderboard/{matchId}
        mockMvc.perform(get("/api/leaderboard/" + matchId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.leaderboard[0].totalPoints").value(10));

        // Global leaderboard aggregates match1 (10) + match2 (10) = 20 for exactFan (0-5 exact on 3 runs)
        mockMvc.perform(get("/api/leaderboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.leaderboard[?(@.name=='exact-fan')].totalPoints").value(org.hamcrest.Matchers.contains(20)))
                .andExpect(jsonPath("$.leaderboard[?(@.name=='exact-fan')].predictionsScored").value(org.hamcrest.Matchers.contains(2)))
                .andExpect(jsonPath("$.leaderboard[?(@.name=='exact-fan')].exactHits").value(org.hamcrest.Matchers.contains(2)));
    }

    @Test
    void recoveryScoresCompletedUnscoredOverOnlyAndRespectsCycleIsolation() {
        User fan = createUser("fan-rec", UserRole.FAN);
        Match match = matchRepository.findById(matchId).orElseThrow();

        // Insert 6 legal balls (6 runs total -> 6-10) directly to simulate crash before scoring
        for (int i = 1; i <= 6; i++) {
            Ball b = new Ball();
            b.setMatch(match);
            b.setCycleNumber(1);
            b.setSeq(i);
            b.setInnings(1);
            b.setOverNumber(1);
            b.setBallInOver(i);
            b.setBatsman("Batter");
            b.setBowler("Bowler");
            b.setRunsOffBat(1);
            b.setExtraRuns(0);
            b.setExtraType(ExtraType.NONE);
            b.setWicket(false);
            b.setLegal(true);
            ballRepository.saveAndFlush(b);
        }

        Prediction completedPred = new Prediction();
        completedPred.setMatch(match);
        completedPred.setCycleNumber(1);
        completedPred.setUser(fan);
        completedPred.setInnings(1);
        completedPred.setOverNumber(1);
        completedPred.setBucket(PredictionBucket.BUCKET_6_10);
        predictionRepository.saveAndFlush(completedPred);

        // Incomplete over 2 prediction must stay unscored
        Prediction incompletePred = new Prediction();
        incompletePred.setMatch(match);
        incompletePred.setCycleNumber(1);
        incompletePred.setUser(fan);
        incompletePred.setInnings(1);
        incompletePred.setOverNumber(2);
        incompletePred.setBucket(PredictionBucket.BUCKET_0_5);
        predictionRepository.saveAndFlush(incompletePred);

        // Cycle 2 same over 1 is allowed (cycle isolation!)
        Prediction cycle2Pred = new Prediction();
        cycle2Pred.setMatch(match);
        cycle2Pred.setCycleNumber(2);
        cycle2Pred.setUser(fan);
        cycle2Pred.setInnings(1);
        cycle2Pred.setOverNumber(1);
        cycle2Pred.setBucket(PredictionBucket.BUCKET_11_PLUS);
        predictionRepository.saveAndFlush(cycle2Pred);

        int recovered = scoringService.recoverUnscoredCompletedOvers();
        assertThat(recovered).isGreaterThanOrEqualTo(1);

        assertThat(predictionRepository.findById(completedPred.getId()).orElseThrow().isScored()).isTrue();
        assertThat(predictionRepository.findById(incompletePred.getId()).orElseThrow().isScored()).isFalse();
        assertThat(predictionRepository.findById(cycle2Pred.getId()).orElseThrow().isScored()).isFalse();
    }

    private void submitAs(User fan, String mId, int innings, int over, String bucket) throws Exception {
        mockMvc.perform(post("/api/matches/" + mId + "/predictions")
                        .header("Authorization", "Bearer " + jwtService.generateToken(fan))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "innings": %d, "over": %d, "bucket": "%s" }
                                """.formatted(innings, over, bucket)))
                .andExpect(status().isCreated());
    }

    private void createMatch(String id, MatchStatus status, int cycle, int innings) {
        Match m = new Match();
        m.setId(id);
        m.setTitle("Test Match " + id);
        m.setTeamA("India");
        m.setTeamB("Australia");
        m.setStatus(status);
        m.setTotalOversLimit(20);
        m.setCurrentCycle(cycle);
        m.setCurrentInnings(innings);
        m.setLastSeq(0L);
        matchRepository.saveAndFlush(m);
    }

    private User createUser(String prefix, UserRole role) {
        String unique = prefix + "-" + UUID.randomUUID().toString().substring(0, 6);
        User u = userRepository.saveAndFlush(
                new User(unique + "@example.com", passwordEncoder.encode("secret123"), prefix, role));
        createdUserIds.add(u.getId());
        return u;
    }
}
