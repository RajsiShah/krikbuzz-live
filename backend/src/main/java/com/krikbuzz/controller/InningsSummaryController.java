package com.krikbuzz.controller;

import com.krikbuzz.dto.InningsSummariesResponse;
import com.krikbuzz.service.InningsSummaryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public read endpoint for AI-generated innings summaries.
 */
@RestController
@RequestMapping("/api/matches")
public class InningsSummaryController {

    private final InningsSummaryService summaryService;

    public InningsSummaryController(InningsSummaryService summaryService) {
        this.summaryService = summaryService;
    }

    @GetMapping("/{id}/summaries")
    public InningsSummariesResponse getSummaries(
            @PathVariable("id") String matchId,
            @RequestParam(value = "cycle", required = false) Integer cycle
    ) {
        return summaryService.getSummaries(matchId, cycle);
    }
}
