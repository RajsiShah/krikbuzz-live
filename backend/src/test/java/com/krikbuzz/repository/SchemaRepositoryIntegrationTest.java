package com.krikbuzz.repository;

import com.krikbuzz.entity.Ball;
import com.krikbuzz.entity.ChatMessage;
import com.krikbuzz.entity.Commentary;
import com.krikbuzz.entity.ExtraType;
import com.krikbuzz.entity.InningsSummary;
import com.krikbuzz.entity.Match;
import com.krikbuzz.entity.MatchStatus;
import com.krikbuzz.entity.Prediction;
import com.krikbuzz.entity.PredictionBucket;
import com.krikbuzz.entity.User;
import com.krikbuzz.entity.UserMatchScore;
import com.krikbuzz.entity.UserMatchScoreId;
import com.krikbuzz.entity.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class SchemaRepositoryIntegrationTest {

    @Autowired private UserRepository userRepository;
    @Autowired private MatchRepository matchRepository;
    @Autowired private BallRepository ballRepository;
    @Autowired private PredictionRepository predictionRepository;
    @Autowired private UserMatchScoreRepository scoreRepository;
    @Autowired private ChatMessageRepository chatMessageRepository;
    @Autowired private CommentaryRepository commentaryRepository;
    @Autowired private InningsSummaryRepository inningsSummaryRepository;

    @Test
    void demoMatchIsSeededByFlyway() {
        Match demo = matchRepository.findById("demo").orElseThrow();
        assertThat(demo.getStatus()).isIn(MatchStatus.LIVE, MatchStatus.INNINGS_BREAK, MatchStatus.COMPLETED);
        assertThat(demo.getCurrentCycle()).isGreaterThanOrEqualTo(1);
        assertThat(demo.getCurrentInnings()).isIn(1, 2);
        assertThat(demo.getTotalOversLimit()).isEqualTo(20);
        assertThat(demo.getLastSeq()).isGreaterThanOrEqualTo(0L);
    }

    @Test
    void duplicateUserEmailIsRejected() {
        userRepository.saveAndFlush(new User("fan1@example.com", "hash1", "Fan One", UserRole.FAN));
        User duplicate = new User("fan1@example.com", "hash2", "Fan Dup", UserRole.FAN);

        assertThatThrownBy(() -> userRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void duplicateBallSeqPerMatchIsRejected() {
        Match demo = matchRepository.findById("demo").orElseThrow();
        ballRepository.saveAndFlush(newBall(demo, 9001L));

        assertThatThrownBy(() -> ballRepository.saveAndFlush(newBall(demo, 9001L)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void duplicatePredictionPerUserInningsOverIsRejectedAndBucketPersists() {
        Match demo = matchRepository.findById("demo").orElseThrow();
        User fan = userRepository.saveAndFlush(new User("pred@example.com", "hash", "Predictor", UserRole.FAN));

        Prediction first = new Prediction();
        first.setMatch(demo);
        first.setCycleNumber(1);
        first.setUser(fan);
        first.setInnings(1);
        first.setOverNumber(5);
        first.setBucket(PredictionBucket.BUCKET_6_10);
        predictionRepository.saveAndFlush(first);

        Prediction loaded = predictionRepository
                .findByUserIdAndMatchIdAndCycleNumberAndInningsAndOverNumber(fan.getId(), "demo", 1, 1, 5)
                .orElseThrow();
        assertThat(loaded.getBucket()).isEqualTo(PredictionBucket.BUCKET_6_10);

        Prediction duplicate = new Prediction();
        duplicate.setMatch(demo);
        duplicate.setCycleNumber(1);
        duplicate.setUser(fan);
        duplicate.setInnings(1);
        duplicate.setOverNumber(5);
        duplicate.setBucket(PredictionBucket.BUCKET_11_PLUS);

        assertThatThrownBy(() -> predictionRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void userMatchScoreCompositeKeyAndLeaderboardOrderingWork() {
        Match demo = matchRepository.findById("demo").orElseThrow();
        User u1 = userRepository.saveAndFlush(new User("lb1@example.com", "hash", "User A", UserRole.FAN));
        User u2 = userRepository.saveAndFlush(new User("lb2@example.com", "hash", "User B", UserRole.FAN));

        UserMatchScore s1 = new UserMatchScore(demo, u1);
        s1.setTotalPoints(13);
        s1.setPredictionsScored(2);
        s1.setExactHits(1);
        s1.setLastScoredAt(Instant.now());

        UserMatchScore s2 = new UserMatchScore(demo, u2);
        s2.setTotalPoints(20);
        s2.setPredictionsScored(2);
        s2.setExactHits(2);
        s2.setLastScoredAt(Instant.now());

        scoreRepository.saveAllAndFlush(List.of(s1, s2));

        assertThat(scoreRepository.findById(new UserMatchScoreId("demo", u2.getId()))).isPresent();

        List<UserMatchScore> ranked = scoreRepository
                .findByMatchIdOrderByTotalPointsDescExactHitsDescLastScoredAtAsc("demo");
        assertThat(ranked).hasSizeGreaterThanOrEqualTo(2);
        assertThat(ranked.get(0).getUser().getId()).isEqualTo(u2.getId());
    }

    @Test
    void duplicateCommentaryForSameBallIsRejected() {
        Match demo = matchRepository.findById("demo").orElseThrow();
        Ball ball = ballRepository.saveAndFlush(newBall(demo, 9002L));

        Commentary c1 = new Commentary();
        c1.setBall(ball);
        c1.setMatch(demo);
        c1.setSeq(ball.getSeq());
        c1.setText("What a cracking drive for four!");
        c1.setProvider("GEMINI");
        commentaryRepository.saveAndFlush(c1);

        Commentary c2 = new Commentary();
        c2.setBall(ball);
        c2.setMatch(demo);
        c2.setSeq(ball.getSeq());
        c2.setText("Duplicate commentary");
        c2.setProvider("GROQ");

        assertThatThrownBy(() -> commentaryRepository.saveAndFlush(c2))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void inningsSummaryJsonbPersistsAndUniqueConstraintWorks() {
        Match demo = matchRepository.findById("demo").orElseThrow();

        InningsSummary summary = new InningsSummary();
        summary.setMatch(demo);
        summary.setCycleNumber(1);
        summary.setInnings(1);
        summary.setHighlights(List.of("Top scorer: 62 off 40", "Best bowler: 3/24", "Biggest over: 18 runs"));
        summary.setProvider("GEMINI");
        inningsSummaryRepository.saveAndFlush(summary);

        InningsSummary loaded = inningsSummaryRepository
                .findByMatchIdAndCycleNumberAndInnings("demo", 1, 1)
                .orElseThrow();
        assertThat(loaded.getHighlights()).hasSize(3);

        InningsSummary dup = new InningsSummary();
        dup.setMatch(demo);
        dup.setCycleNumber(1);
        dup.setInnings(1);
        dup.setHighlights(List.of("Dup 1", "Dup 2", "Dup 3"));
        dup.setProvider("GROQ");

        assertThatThrownBy(() -> inningsSummaryRepository.saveAndFlush(dup))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void chatMessagePersistsAndQueriesLatestFirst() {
        Match demo = matchRepository.findById("demo").orElseThrow();
        User fan = userRepository.saveAndFlush(new User("chat@example.com", "hash", "Chatter", UserRole.FAN));

        ChatMessage msg = new ChatMessage();
        msg.setMatch(demo);
        msg.setUser(fan);
        msg.setUserName(fan.getName());
        msg.setMessageText("What a great six!");
        msg.setModerationStatus("APPROVED");
        msg.setModerationProvider("GEMINI");
        chatMessageRepository.saveAndFlush(msg);

        List<ChatMessage> recent = chatMessageRepository
                .findByMatchIdOrderByCreatedAtDesc("demo", PageRequest.of(0, 10));
        assertThat(recent).extracting(ChatMessage::getMessageText).contains("What a great six!");
    }

    private Ball newBall(Match match, long seq) {
        Ball b = new Ball();
        b.setMatch(match);
        b.setCycleNumber(1);
        b.setSeq(seq);
        b.setInnings(1);
        b.setOverNumber(1);
        b.setBallInOver(1);
        b.setBatsman("Virat Kohli");
        b.setBowler("Mitchell Starc");
        b.setRunsOffBat(4);
        b.setExtraRuns(0);
        b.setExtraType(ExtraType.NONE);
        b.setWicket(false);
        b.setLegal(true);
        return b;
    }
}
