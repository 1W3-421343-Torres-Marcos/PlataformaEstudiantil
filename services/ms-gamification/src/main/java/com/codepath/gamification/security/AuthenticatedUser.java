package com.codepath.gamification.security;

import java.util.UUID;

public record AuthenticatedUser(
        UUID userId,
        Role role,
        String email,
        String legajo,
        String correlationId
) {
}
