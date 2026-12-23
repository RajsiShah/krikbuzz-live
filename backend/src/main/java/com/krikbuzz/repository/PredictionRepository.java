package com.krikbuzz.repository;

import com.krikbuzz.entity.Prediction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PredictionRepository extends JpaRepository<Prediction, UUID> {

    List<Prediction> findByMatchIdAndCycleNumberAndInningsAndOverNumberAndScoredFalse(
            String matchId, int cycleNumber, int innings, int overNumber);

    Optional<Prediction> findByUserIdAndMatchIdAndCycleNumberAndInningsAndOverNumber(
            UUID userId, String matchId, int cycleNumber, int innings, int overNumber);

    List<Prediction> findByUserIdAndMatchIdAndCycleNumberOrderByInningsAscOverNumberAsc(
            UUID userId, String matchId, int cycleNumber);

    Page<Prediction> findByUserIdAndMatchIdOrderByCreatedAtDesc(UUID userId, String matchId, Pageable pageable);

    Page<Prediction> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    /**
     * Atomic conditional update guaranteeing exactly-once prediction scoring.
     * Returns 1 only for the first caller that transitions scored from false to true.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            UPDATE Prediction p
            SET p.actualRuns = :actualRuns,
                p.pointsAwarded = :pointsAwarded,
                p.scored = true,
                p.scoredAt = :scoredAt
            WHERE p.id = :id AND p.scored = false
            """)
    int markScoredIfUnscored(
            @Param("id") UUID id,
            @Param("actualRuns") int actualRuns,
            @Param("pointsAwarded") int pointsAwarded,
            @Param("scoredAt") Instant scoredAt
    );

    @Query(value = """
            SELECT p.user_id AS user_id, COUNT(*)::bigint AS cnt
            FROM predictions p
            WHERE p.match_id = :matchId
              AND p.scored = TRUE
              AND p.points_awarded = 3
            GROUP BY p.user_id
            """, nativeQuery = true)
    List<Object[]> countAdjacentHitsByMatch(@Param("matchId") String matchId);

    @Query(value = """
            SELECT p.user_id AS user_id, COUNT(*)::bigint AS cnt
            FROM predictions p
            WHERE p.scored = TRUE
              AND p.points_awarded = 3
            GROUP BY p.user_id
            """, nativeQuery = true)
    List<Object[]> countAdjacentHitsGlobal();

    /**
     * Finds distinct (match_id, cycle_number, innings, over_number) tuples that still have
     * unscored predictions even though at least 6 legal deliveries are committed for that over.
     */
    @Query(value = """
            SELECT DISTINCT p.match_id, p.cycle_number, p.innings, p.over_number
            FROM predictions p
            WHERE p.scored = FALSE
              AND (
                  SELECT COUNT(*)
                  FROM balls b
                  WHERE b.match_id = p.match_id
                    AND b.cycle_number = p.cycle_number
                    AND b.innings = p.innings
                    AND b.over_number = p.over_number
                    AND b.is_legal = TRUE
              ) >= 6
            """, nativeQuery = true)
    List<Object[]> findCompletedOversWithUnscoredPredictions();
}
