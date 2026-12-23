package com.krikbuzz.controller;

import com.krikbuzz.dto.LeaderboardResponse;
import com.krikbuzz.service.LeaderboardService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class LeaderboardController {

    private final LeaderboardService leaderboardService;

    public LeaderboardController(LeaderboardService leaderboardService) {
        this.leaderboardService = leaderboardService;
    }

    @GetMapping("/api/matches/{id}/leaderboard")
    public ResponseEntity<LeaderboardResponse> getMatchLeaderboard(
            @PathVariable String id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(leaderboardService.getMatchLeaderboard(id, page, size));
    }

    @GetMapping("/api/leaderboard/{matchId}")
    public ResponseEntity<LeaderboardResponse> getMatchLeaderboardAlias(
            @PathVariable String matchId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(leaderboardService.getMatchLeaderboard(matchId, page, size));
    }

    @GetMapping("/api/leaderboard")
    public ResponseEntity<LeaderboardResponse> getGlobalLeaderboard(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(leaderboardService.getGlobalLeaderboard(page, size));
    }
}
