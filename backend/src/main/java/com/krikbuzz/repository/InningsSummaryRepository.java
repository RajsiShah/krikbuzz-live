package com.krikbuzz.repository;

import com.krikbuzz.entity.InningsSummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InningsSummaryRepository extends JpaRepository<InningsSummary, UUID> {

    Optional<InningsSummary> findByMatchIdAndCycleNumberAndInnings(
            String matchId, int cycleNumber, int innings);

    boolean existsByMatchIdAndCycleNumberAndInnings(
            String matchId, int cycleNumber, int innings);

    List<InningsSummary> findByMatchIdAndCycleNumberOrderByInningsAsc(
            String matchId, int cycleNumber);

    List<InningsSummary> findByMatchIdOrderByCycleNumberAscInningsAsc(String matchId);

    /**
     * Atomic idempotent insert guarded by uk_innings_summaries (match_id, cycle_number, innings).
     * Returns 1 ONLY for the winning writer; 0 if a summary already exists.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = """
            INSERT INTO innings_summaries (id, match_id, cycle_number, innings, highlights, provider, created_at)
            VALUES (:id, :matchId, :cycleNumber, :innings, CAST(:highlightsJson AS jsonb), :provider, :createdAt)
            ON CONFLICT (match_id, cycle_number, innings) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("matchId") String matchId,
            @Param("cycleNumber") int cycleNumber,
            @Param("innings") int innings,
            @Param("highlightsJson") String highlightsJson,
            @Param("provider") String provider,
            @Param("createdAt") Instant createdAt
    );
}
