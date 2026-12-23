package com.krikbuzz.controller;

import com.krikbuzz.entity.Ball;
import com.krikbuzz.entity.ExtraType;
import com.krikbuzz.entity.Match;
import com.krikbuzz.entity.MatchStatus;
import com.krikbuzz.repository.BallRepository;
import com.krikbuzz.repository.InningsSummaryRepository;
import com.krikbuzz.repository.MatchRepository;
import com.krikbuzz.service.InningsSummaryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.simulator.enabled=false",
        "app.commentary.enabled=false",
        "app.realtime.broker=local"
})
class InningsSummaryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MatchRepository matchRepository;

    @Autowired
    private BallRepository ballRepository;

    @Autowired
    private InningsSummaryRepository summaryRepository;

    @Autowired
    private InningsSummaryService summaryService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String testMatchId;

    @BeforeEach
    void setUp() {
        testMatchId = "sum-test-" + UUID.randomUUID().toString().substring(0, 8);
        Match match = new Match();
        match.setId(testMatchId);
        match.setTitle("Summary Test Match");
        match.setTeamA("IND");
        match.setTeamB("AUS");
        match.setStatus(MatchStatus.INNINGS_BREAK);
        match.setTotalOversLimit(20);
        match.setCurrentCycle(1);
        match.setCurrentInnings(1);
        match.setLastSeq(2L);
        match = matchRepository.saveAndFlush(match);

        Ball b1 = new Ball();
        b1.setMatch(match);
        b1.setCycleNumber(1);
        b1.setInnings(1);
        b1.setSeq(1L);
        b1.setOverNumber(1);
        b1.setBallInOver(1);
        b1.setBatsman("Rohit");
        b1.setBowler("Starc");
        b1.setRunsOffBat(4);
        b1.setExtraRuns(0);
        b1.setExtraType(ExtraType.NONE);
        b1.setLegal(true);
        b1.setWicket(false);
        ballRepository.saveAndFlush(b1);

        Ball b2 = new Ball();
        b2.setMatch(match);
        b2.setCycleNumber(2);
        b2.setInnings(1);
        b2.setSeq(2L);
        b2.setOverNumber(1);
        b2.setBallInOver(1);
        b2.setBatsman("Kohli");
        b2.setBowler("Cummins");
        b2.setRunsOffBat(6);
        b2.setExtraRuns(0);
        b2.setExtraType(ExtraType.NONE);
        b2.setLegal(true);
        b2.setWicket(false);
        ballRepository.saveAndFlush(b2);
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM innings_summaries WHERE match_id = ?", testMatchId);
        jdbcTemplate.update("DELETE FROM balls WHERE match_id = ?", testMatchId);
        jdbcTemplate.update("DELETE FROM matches WHERE id = ?", testMatchId);
    }

    @Test
    void enforcesAtomicDuplicatePreventionAndCycleFiltering() throws Exception {
        boolean first = summaryService.generateAndSave(testMatchId, 1, 1);
        boolean duplicate = summaryService.generateAndSave(testMatchId, 1, 1);
        boolean cycleTwo = summaryService.generateAndSave(testMatchId, 2, 1);

        assertThat(first).isTrue();
        assertThat(duplicate).isFalse();
        assertThat(cycleTwo).isTrue();
        assertThat(summaryRepository.findByMatchIdOrderByCycleNumberAscInningsAsc(testMatchId)).hasSize(2);

        // Public endpoint without auth token returns both summaries ordered by cycle, innings.
        mockMvc.perform(get("/api/matches/{id}/summaries", testMatchId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchId").value(testMatchId))
                .andExpect(jsonPath("$.summaries.length()").value(2))
                .andExpect(jsonPath("$.summaries[0].cycleNumber").value(1))
                .andExpect(jsonPath("$.summaries[0].highlights.length()").value(3))
                .andExpect(jsonPath("$.summaries[1].cycleNumber").value(2))
                .andExpect(jsonPath("$.summaries[1].highlights.length()").value(3));

        // Optional cycle filtering isolates cycle 1 only.
        mockMvc.perform(get("/api/matches/{id}/summaries", testMatchId).param("cycle", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summaries.length()").value(1))
                .andExpect(jsonPath("$.summaries[0].cycleNumber").value(1));

        // Unknown match returns 404.
        mockMvc.perform(get("/api/matches/{id}/summaries", "does-not-exist"))
                .andExpect(status().isNotFound());
    }
}
