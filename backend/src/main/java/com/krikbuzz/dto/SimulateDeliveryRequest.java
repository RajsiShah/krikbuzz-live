package com.krikbuzz.dto;

import com.krikbuzz.entity.ExtraType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record SimulateDeliveryRequest(
        @Min(value = 0, message = "runsOffBat must be >= 0")
        @Max(value = 6, message = "runsOffBat must be <= 6")
        Integer runsOffBat,

        @Min(value = 0, message = "extraRuns must be >= 0")
        @Max(value = 6, message = "extraRuns must be <= 6")
        Integer extraRuns,

        ExtraType extraType,
        Boolean isWicket,
        String wicketType,
        String batsman,
        String bowler
) {
}
