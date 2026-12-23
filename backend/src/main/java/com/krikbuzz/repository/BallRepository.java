package com.krikbuzz.repository;

import com.krikbuzz.entity.Ball;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BallRepository extends JpaRepository<Ball, UUID> {

    List<Ball> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId, long sinceSeq);

    Optional<Ball> findByMatchIdAndSeq(String matchId, long seq);

    List<Ball> findByMatchIdAndCycleNumberAndInningsOrderBySeqAsc(
            String matchId, int cycleNumber, int innings);

    List<Ball> findByMatchIdAndCycleNumberAndInningsAndOverNumberOrderBySeqAsc(
            String matchId, int cycleNumber, int innings, int overNumber);

    boolean existsByMatchIdAndCycleNumberAndInningsAndOverNumber(
            String matchId, int cycleNumber, int innings, int overNumber);
}
