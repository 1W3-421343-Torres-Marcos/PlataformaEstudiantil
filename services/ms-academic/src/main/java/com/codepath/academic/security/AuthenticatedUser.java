package com.codepath.academic.security;

import java.util.UUID;

/**
 * Identidad verificada propagada por el API Gateway (sin consultar db_iam).
 */
public record AuthenticatedUser(
        UUID userId,
        Role role,
        String email,
        String legajo,
        String correlationId
) {
}
