package com.krikbuzz.entity;

import java.util.Arrays;

public enum PredictionBucket {
    BUCKET_0_5("0-5"),
    BUCKET_6_10("6-10"),
    BUCKET_11_PLUS("11+");

    private final String value;

    PredictionBucket(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public static PredictionBucket fromValue(String value) {
        return Arrays.stream(values())
                .filter(b -> b.value.equals(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Invalid prediction bucket: " + value));
    }
}
