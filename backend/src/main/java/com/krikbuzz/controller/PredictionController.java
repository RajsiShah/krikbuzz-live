package com.krikbuzz.controller;

import com.krikbuzz.dto.CreatePredictionRequest;
import com.krikbuzz.dto.PredictionDto;
import com.krikbuzz.dto.PredictionsResponse;
import com.krikbuzz.security.UserPrincipal;
import com.krikbuzz.service.PredictionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PredictionController {

    private final PredictionService predictionService;

    public PredictionController(PredictionService predictionService) {
        this.predictionService = predictionService;
    }

    @PostMapping("/api/matches/{id}/predictions")
    @PreAuthorize("hasRole('FAN')")
    public ResponseEntity<PredictionDto> submitPrediction(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreatePredictionRequest request
    ) {
        PredictionDto created = predictionService.submitPrediction(id, principal.id(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/api/matches/{id}/predictions/me")
    public ResponseEntity<PredictionsResponse> getMyMatchPredictions(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(predictionService.getMyPredictionsForMatch(id, principal.id(), page, size));
    }

    @GetMapping("/api/predictions/me")
    public ResponseEntity<PredictionsResponse> getMyPredictions(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String matchId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(predictionService.getMyPredictions(principal.id(), matchId, page, size));
    }
}
