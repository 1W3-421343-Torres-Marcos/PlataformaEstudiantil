package com.codepath.gamification.domain.model;

/**
 * Estado academico final asignado manualmente por el docente al cierre del curso (RF-RNK-12).
 */
public enum FinalAcademicStatus {
    PROMOCIONADO,
    REGULAR,
    NO_REGULAR,
    ABANDONO;

    public static FinalAcademicStatus parseStrict(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return FinalAcademicStatus.valueOf(raw.trim().toUpperCase());
    }
}
