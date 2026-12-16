package com.codepath.engagement.domain.model;

public enum SurveyKind {
    COURSE_CLOSING,
    PLATFORM_30D,
    PLATFORM_PERIOD;

    public static SurveyKind parseStrict(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("survey_kind requerido");
        }
        return SurveyKind.valueOf(raw.trim().toUpperCase());
    }
}
