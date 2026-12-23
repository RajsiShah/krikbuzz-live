package com.krikbuzz.dto;

import java.util.List;

public record PredictionsResponse(
        List<PredictionDto> predictions,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
