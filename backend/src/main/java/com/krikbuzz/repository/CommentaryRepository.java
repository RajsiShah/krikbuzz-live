package com.krikbuzz.repository;

import com.krikbuzz.entity.Commentary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CommentaryRepository extends JpaRepository<Commentary, UUID> {

    Optional<Commentary> findByBallId(UUID ballId);

    boolean existsByBallId(UUID ballId);

    List<Commentary> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId, long sinceSeq);

    /**
     * Atomic idempotent insert guarded by uk_commentaries_ball.
     * Returns 1 ONLY for the winning writer; 0 if commentary already existed.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = """
            INSERT INTO commentaries (id, ball_id, match_id, seq, text, provider, created_at)
            VALUES (:id, :ballId, :matchId, :seq, :text, :provider, :createdAt)
            ON CONFLICT (ball_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("ballId") UUID ballId,
            @Param("matchId") String matchId,
            @Param("seq") long seq,
            @Param("text") String text,
            @Param("provider") String provider,
            @Param("createdAt") Instant createdAt
    );

    @Query(value = """
            SELECT b.id, b.match_id, b.seq, b.innings, b.over_number, b.ball_in_over,
                   b.batsman, b.bowler, b.runs_off_bat, b.extra_runs, b.extra_type,
                   b.is_wicket, b.wicket_type, b.is_legal, b.created_at
            FROM balls b
            LEFT JOIN commentaries c ON c.ball_id = b.id
            WHERE c.id IS NULL
              AND b.created_at >= :cutoff
            ORDER BY b.created_at ASC, b.seq ASC
            LIMIT :batchSize
            """, nativeQuery = true)
    List<Object[]> findBallsMissingCommentarySince(
            @Param("cutoff") Instant cutoff,
            @Param("batchSize") int batchSize
    );
}
