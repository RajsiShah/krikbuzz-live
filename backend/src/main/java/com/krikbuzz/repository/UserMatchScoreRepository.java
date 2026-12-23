package com.krikbuzz.repository;

import com.krikbuzz.entity.UserMatchScore;
import com.krikbuzz.entity.UserMatchScoreId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface UserMatchScoreRepository extends JpaRepository<UserMatchScore, UserMatchScoreId> {

    List<UserMatchScore> findByMatchIdOrderByTotalPointsDescExactHitsDescLastScoredAtAsc(String matchId);

    @Query(
            value = """
                    SELECT ums.user_id, u.name, ums.total_points, ums.predictions_scored, ums.exact_hits, ums.last_scored_at
                    FROM user_match_scores ums
                    JOIN users u ON u.id = ums.user_id
                    WHERE ums.match_id = :matchId
                    ORDER BY ums.total_points DESC, ums.exact_hits DESC, ums.last_scored_at ASC NULLS LAST
                    """,
            countQuery = "SELECT COUNT(*) FROM user_match_scores WHERE match_id = :matchId",
            nativeQuery = true
    )
    Page<Object[]> findMatchLeaderboardPage(@Param("matchId") String matchId, Pageable pageable);

    @Query(
            value = """
                    SELECT ums.user_id,
                           u.name,
                           SUM(ums.total_points)::int AS total_points,
                           SUM(ums.predictions_scored)::int AS predictions_scored,
                           SUM(ums.exact_hits)::int AS exact_hits,
                           MAX(ums.last_scored_at) AS last_scored_at
                    FROM user_match_scores ums
                    JOIN users u ON u.id = ums.user_id
                    GROUP BY ums.user_id, u.name
                    ORDER BY total_points DESC, exact_hits DESC, last_scored_at ASC NULLS LAST
                    """,
            countQuery = "SELECT COUNT(DISTINCT user_id) FROM user_match_scores",
            nativeQuery = true
    )
    Page<Object[]> findGlobalLeaderboardPage(Pageable pageable);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = """
            INSERT INTO user_match_scores (match_id, user_id, total_points, predictions_scored, exact_hits, last_scored_at)
            VALUES (:matchId, :userId, :points, 1, :exactHit, :scoredAt)
            ON CONFLICT (match_id, user_id) DO UPDATE SET
                total_points = user_match_scores.total_points + EXCLUDED.total_points,
                predictions_scored = user_match_scores.predictions_scored + 1,
                exact_hits = user_match_scores.exact_hits + EXCLUDED.exact_hits,
                last_scored_at = EXCLUDED.last_scored_at
            """, nativeQuery = true)
    void upsertScoreIncrement(
            @Param("matchId") String matchId,
            @Param("userId") UUID userId,
            @Param("points") int points,
            @Param("exactHit") int exactHit,
            @Param("scoredAt") Instant scoredAt
    );
}
