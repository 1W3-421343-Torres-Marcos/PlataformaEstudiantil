package com.codepath.iam.domain.model;

/**
 * Estado operativo del usuario; nunca hay borrado fisico (RF-NFR-01).
 */
public enum UserStatus {
    PENDING_ACTIVATION,
    ACTIVE,
    DEACTIVATED
}
