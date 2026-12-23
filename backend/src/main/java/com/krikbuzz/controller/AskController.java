package com.krikbuzz.controller;

import com.krikbuzz.dto.AskMatchRequest;
import com.krikbuzz.dto.AskMatchResponse;
import com.krikbuzz.security.UserPrincipal;
import com.krikbuzz.service.AskMatchService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/matches/{id}/ask")
public class AskController {

    private final AskMatchService askMatchService;

    public AskController(AskMatchService askMatchService) {
        this.askMatchService = askMatchService;
    }

    @PostMapping
    public ResponseEntity<AskMatchResponse> ask(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody AskMatchRequest request
    ) {
        return ResponseEntity.ok(askMatchService.ask(id, principal.id(), request.question()));
    }
}
