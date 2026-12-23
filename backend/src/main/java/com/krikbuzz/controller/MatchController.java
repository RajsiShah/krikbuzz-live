package com.krikbuzz.controller;

import com.krikbuzz.dto.BallsResponse;
import com.krikbuzz.dto.MatchesResponse;
import com.krikbuzz.dto.SimulateDeliveryRequest;
import com.krikbuzz.dto.SimulateDeliveryResponse;
import com.krikbuzz.exception.BadRequestException;
import com.krikbuzz.service.BallService;
import com.krikbuzz.service.MatchService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/matches")
public class MatchController {

    private final MatchService matchService;
    private final BallService ballService;

    public MatchController(MatchService matchService, BallService ballService) {
        this.matchService = matchService;
        this.ballService = ballService;
    }

    @GetMapping
    public ResponseEntity<MatchesResponse> getMatches() {
        return ResponseEntity.ok(new MatchesResponse(matchService.getAllMatches()));
    }

    @GetMapping("/{id}/balls")
    public ResponseEntity<BallsResponse> getBalls(
            @PathVariable String id,
            @RequestParam(name = "since", defaultValue = "0") long since
    ) {
        if (since < 0) {
            throw new BadRequestException("Query parameter 'since' must be >= 0.");
        }
        return ResponseEntity.ok(new BallsResponse(ballService.getBallsSince(id, since)));
    }

    @PostMapping("/{id}/simulate")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<SimulateDeliveryResponse> simulate(
            @PathVariable String id,
            @Valid @RequestBody(required = false) SimulateDeliveryRequest request
    ) {
        return ResponseEntity.ok(ballService.simulateManualDelivery(id, request));
    }
}
