package com.krikbuzz.dto;

import java.util.List;

public record InningsSummariesResponse(
        String matchId,
        List<InningsSummaryDto> summaries
) {
}
