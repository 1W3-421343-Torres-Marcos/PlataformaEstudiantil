package com.codepath.iam.security;

import com.codepath.iam.domain.model.Role;

import java.util.UUID;

/**
 * Identidad verificada inyectada por el API Gateway mediante headers internos confiables.
 */
public record AuthenticatedUser(
        UUID userId,
        Role role,
        String correlationId
) {
}
