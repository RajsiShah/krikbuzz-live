package com.krikbuzz.service;

import com.krikbuzz.entity.PredictionBucket;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PredictionScoringServiceTest {

    @Test
    void classifiesRunBucketsAccurately() {
        assertThat(PredictionScoringService.bucketForRuns(0)).isEqualTo(PredictionBucket.BUCKET_0_5);
        assertThat(PredictionScoringService.bucketForRuns(5)).isEqualTo(PredictionBucket.BUCKET_0_5);
        assertThat(PredictionScoringService.bucketForRuns(6)).isEqualTo(PredictionBucket.BUCKET_6_10);
        assertThat(PredictionScoringService.bucketForRuns(10)).isEqualTo(PredictionBucket.BUCKET_6_10);
        assertThat(PredictionScoringService.bucketForRuns(11)).isEqualTo(PredictionBucket.BUCKET_11_PLUS);
        assertThat(PredictionScoringService.bucketForRuns(24)).isEqualTo(PredictionBucket.BUCKET_11_PLUS);
    }

    @Test
    void awardsExactAdjacentAndOppositePoints() {
        // Exact matches -> 10
        assertThat(PredictionScoringService.calculatePoints(PredictionBucket.BUCKET_0_5, 4)).isEqualTo(10);
        assertThat(PredictionScoringService.calculatePoints(PredictionBucket.BUCKET_6_10, 8)).isEqualTo(10);
        assertThat(PredictionScoringService.calculatePoints(PredictionBucket.BUCKET_11_PLUS, 14)).isEqualTo(10);

        // Adjacent -> 3
        assertThat(PredictionScoringService.calculatePoints(PredictionBucket.BUCKET_0_5, 8)).isEqualTo(3);
        assertThat(PredictionScoringService.calculatePoints(PredictionBucket.BUCKET_6_10, 4)).isEqualTo(3);
        assertThat(PredictionScoringService.calculatePoints(PredictionBucket.BUCKET_6_10, 12)).isEqualTo(3);
        assertThat(PredictionScoringService.calculatePoints(PredictionBucket.BUCKET_11_PLUS, 10)).isEqualTo(3);

        // Opposite -> 0
        assertThat(PredictionScoringService.calculatePoints(PredictionBucket.BUCKET_0_5, 15)).isEqualTo(0);
        assertThat(PredictionScoringService.calculatePoints(PredictionBucket.BUCKET_11_PLUS, 3)).isEqualTo(0);
    }

    @Test
    void calculatesExactAccuracySafely() {
        assertThat(LeaderboardService.calculateExactAccuracy(0, 0)).isZero();
        assertThat(LeaderboardService.calculateExactAccuracy(1, 2)).isEqualTo(50.0);
        assertThat(LeaderboardService.calculateExactAccuracy(1, 3)).isEqualTo(33.33);
        assertThat(LeaderboardService.calculateExactAccuracy(3, 3)).isEqualTo(100.0);
    }
}
