package com.codepath.engagement.infrastructure.chat;

import com.codepath.engagement.domain.service.DomainException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Valida texto enriquecido/markdown liviano y prohibe estrictamente archivos,
 * imagenes embebidas, SVG, iframes y scripts (RF-CHT-01..06).
 */
@Component
public class ChatContentSanitizer {

    private static final int MAX_MESSAGE_LENGTH = 4000;

    private static final Pattern FORBIDDEN_HTML_OR_MEDIA = Pattern.compile(
            "(?is)<\\s*(?:img|svg|iframe|script|object|embed|video|audio|source)\\b"
                    + "|!\\[[^\\]]*]\\([^)]*\\)"
                    + "|data\\s*:\\s*(?:image|video|audio|application)/"
    );

    public String validateAndTrim(String content, List<?> attachments) {
        if (attachments != null && !attachments.isEmpty()) {
            throw DomainException.badRequest(
                    "CHAT_ATTACHMENTS_FORBIDDEN",
                    "El chat interno no admite archivos adjuntos ni imagenes."
            );
        }
        String trimmed = content == null ? "" : content.trim();
        if (trimmed.isEmpty()) {
            throw DomainException.badRequest(
                    "CHAT_MESSAGE_EMPTY",
                    "El mensaje no puede estar vacio."
            );
        }
        if (trimmed.length() > MAX_MESSAGE_LENGTH) {
            throw DomainException.badRequest(
                    "CHAT_MESSAGE_TOO_LONG",
                    "El mensaje supera el limite maximo permitido de 4000 caracteres."
            );
        }
        if (FORBIDDEN_HTML_OR_MEDIA.matcher(trimmed).find()) {
            throw DomainException.badRequest(
                    "CHAT_ATTACHMENTS_FORBIDDEN",
                    "No se permiten imagenes, etiquetas multimedia ni scripts en el chat interno."
            );
        }
        return trimmed;
    }
}
