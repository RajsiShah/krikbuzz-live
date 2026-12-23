package com.krikbuzz.service;

import com.krikbuzz.dto.MatchDto;
import com.krikbuzz.dto.ScoreboardDto;
import com.krikbuzz.entity.Ball;
import com.krikbuzz.entity.Match;
import com.krikbuzz.repository.BallRepository;
import com.krikbuzz.repository.MatchRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class MatchService {

    private final MatchRepository matchRepository;
    private final BallRepository ballRepository;

    public MatchService(MatchRepository matchRepository, BallRepository ballRepository) {
        this.matchRepository = matchRepository;
        this.ballRepository = ballRepository;
    }

    @Transactional(readOnly = true)
    public List<MatchDto> getAllMatches() {
        return matchRepository.findAll().stream()
                .map(this::toMatchDto)
                .toList();
    }

    private MatchDto toMatchDto(Match match) {
        List<Ball> inningsBalls = ballRepository.findByMatchIdAndCycleNumberAndInningsOrderBySeqAsc(
                match.getId(), match.getCurrentCycle(), match.getCurrentInnings());
        ScoreboardDto scoreboard = ScoringEngine.calculateScoreboard(match, inningsBalls);
        return new MatchDto(
                match.getId(),
                match.getTitle(),
                match.getTeamA(),
                match.getTeamB(),
                match.getStatus().name(),
                match.getTotalOversLimit(),
                match.getCurrentCycle(),
                match.getCurrentInnings(),
                match.getTargetRuns(),
                match.getLastSeq(),
                scoreboard
        );
    }
}
