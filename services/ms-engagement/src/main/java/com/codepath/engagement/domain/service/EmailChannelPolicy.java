package com.codepath.engagement.domain.service;

import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Politica estricta de salida SMTP: emails transaccionales exclusivamente para registro y padron.
 */
@Component
public class EmailChannelPolicy {

    private static final Set<String> SMTP_ALLOWED_EVENT_TYPES = Set.of(
            "user.activation.requested",
            "course.enrollment.validated",
            "course.enrollment.pending",
            "course.enrollment.exception_granted"
    );

    public boolean isEmailAllowed(String eventType) {
        return eventType != null && SMTP_ALLOWED_EVENT_TYPES.contains(eventType);
    }
}
