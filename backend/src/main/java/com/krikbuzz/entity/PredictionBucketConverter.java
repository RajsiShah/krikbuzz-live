package com.krikbuzz.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = false)
public class PredictionBucketConverter implements AttributeConverter<PredictionBucket, String> {

    @Override
    public String convertToDatabaseColumn(PredictionBucket attribute) {
        return attribute == null ? null : attribute.getValue();
    }

    @Override
    public PredictionBucket convertToEntityAttribute(String dbData) {
        return dbData == null ? null : PredictionBucket.fromValue(dbData);
    }
}
