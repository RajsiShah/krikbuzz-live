package com.krikbuzz.service;

import com.krikbuzz.dto.BallDto;
import com.krikbuzz.dto.SimulateDeliveryRequest;
import com.krikbuzz.dto.SimulateDeliveryResponse;
import com.krikbuzz.entity.ExtraType;
import com.krikbuzz.entity.Match;
import com.krikbuzz.repository.MatchRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
@TestPropertySource(properties = {"app.simulator.enabled=false", "app.commentary.enabled=false"})
class BallServiceIntegrationTest {

    @Autowired private BallService ballService;
    @Autowired private MatchRepository matchRepository;

    @Test
    void manualDeliveriesIncrementSeqMonotonicallyAndApplyWideRule() {
        Match before = matchRepository.findById("demo").orElseThrow();
        long startSeq = before.getLastSeq();

        SimulateDeliveryResponse six = ballService.simulateManualDelivery(
                "demo",
                new SimulateDeliveryRequest(6, 0, ExtraType.NONE, false, null, "Virat Kohli", "Mitchell Starc")
        );
        SimulateDeliveryResponse wide = ballService.simulateManualDelivery(
                "demo",
                new SimulateDeliveryRequest(0, 1, ExtraType.WIDE, false, null, "Virat Kohli", "Mitchell Starc")
        );

        assertThat(six.type()).isEqualTo("ball");
        assertThat(six.seq()).isEqualTo(startSeq + 1);
        assertThat(wide.seq()).isEqualTo(startSeq + 2);
        assertThat(wide.ball().isLegal()).isFalse();
        assertThat(wide.ball().extraType()).isEqualTo("WIDE");
        assertThat(wide.scoreboard().legalBalls()).isEqualTo(six.scoreboard().legalBalls());
        assertThat(wide.scoreboard().totalRuns()).isEqualTo(six.scoreboard().totalRuns() + 1);

        List<BallDto> replayed = ballService.getBallsSince("demo", startSeq);
        assertThat(replayed).extracting(BallDto::seq).containsExactly(startSeq + 1, startSeq + 2);
    }

    @Test
    void simulateTickIfLeaderGeneratesDelivery() {
        Match before = matchRepository.findById("demo").orElseThrow();
        long startSeq = before.getLastSeq();

        SimulateDeliveryResponse response = ballService.simulateTickIfLeader("demo").orElseThrow();
        assertThat(response.seq()).isEqualTo(startSeq + 1);
        assertThat(response.matchId()).isEqualTo("demo");
    }
}
