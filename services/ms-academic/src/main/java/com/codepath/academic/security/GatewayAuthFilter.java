package com.codepath.academic.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Valida secreto interno del API Gateway y extrae identidad verificada + X-User-Email + X-User-Legajo + X-Correlation-Id.
 */
@Component
public class GatewayAuthFilter extends OncePerRequestFilter {

    public static final String ATTR_AUTHENTICATED_USER = "codepath.authenticatedUser";
    public static final String HEADER_USER_ID = "X-User-Id";
    public static final String HEADER_USER_ROLE = "X-User-Role";
    public static final String HEADER_USER_EMAIL = "X-User-Email";
    public static final String HEADER_USER_LEGAJO = "X-User-Legajo";
    public static final String HEADER_CORRELATION_ID = "X-Correlation-Id";
    public static final String HEADER_GATEWAY_SECRET = "X-Gateway-Secret";
    public static final String MDC_CORRELATION_ID = "correlationId";

    private final byte[] expectedSecretBytes;
    private final ObjectMapper objectMapper;

    public GatewayAuthFilter(
            @Value("${app.security.gateway-internal-secret}") String gatewayInternalSecret,
            ObjectMapper objectMapper
    ) {
        if (!StringUtils.hasText(gatewayInternalSecret)) {
            throw new IllegalStateException("app.security.gateway-internal-secret no puede estar vacio.");
        }
        this.expectedSecretBytes = gatewayInternalSecret.getBytes(StandardCharsets.UTF_8);
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String correlationId = resolveCorrelationId(request);
        MDC.put(MDC_CORRELATION_ID, correlationId);
        response.setHeader(HEADER_CORRELATION_ID, correlationId);

        try {
            String path = request.getRequestURI();
            if ("/actuator/health".equals(path) || "/api/v1/academic/health".equals(path)) {
                filterChain.doFilter(request, response);
                return;
            }
            if (!path.startsWith("/api/v1/academic/")) {
                filterChain.doFilter(request, response);
                return;
            }

            String providedSecret = request.getHeader(HEADER_GATEWAY_SECRET);
            if (!StringUtils.hasText(providedSecret) || !MessageDigest.isEqual(
                    expectedSecretBytes,
                    providedSecret.getBytes(StandardCharsets.UTF_8))) {
                writeError(response, HttpStatus.UNAUTHORIZED, "GATEWAY_AUTH_REQUIRED",
                        "Acceso directo no autorizado fuera del API Gateway", correlationId);
                return;
            }

            String rawUserId = request.getHeader(HEADER_USER_ID);
            String rawRole = request.getHeader(HEADER_USER_ROLE);
            if (!StringUtils.hasText(rawUserId) || !StringUtils.hasText(rawRole)) {
                writeError(response, HttpStatus.UNAUTHORIZED, "MISSING_IDENTITY_HEADERS",
                        "Faltan headers internos de identidad", correlationId);
                return;
            }

            UUID userId;
            Role role;
            try {
                userId = UUID.fromString(rawUserId.trim());
                role = Role.valueOf(rawRole.trim().toUpperCase());
            } catch (IllegalArgumentException ex) {
                writeError(response, HttpStatus.UNAUTHORIZED, "INVALID_IDENTITY_HEADERS",
                        "Headers internos de identidad invalidos", correlationId);
                return;
            }

            if (path.startsWith("/api/v1/academic/admin") && role != Role.ADMIN) {
                writeError(response, HttpStatus.FORBIDDEN, "ADMIN_ROLE_REQUIRED",
                        "Operacion restringida exclusivamente al rol ADMIN", correlationId);
                return;
            }

            String email = request.getHeader(HEADER_USER_EMAIL);
            String legajo = request.getHeader(HEADER_USER_LEGAJO);
            request.setAttribute(ATTR_AUTHENTICATED_USER, new AuthenticatedUser(
                    userId,
                    role,
                    email != null ? email.trim() : null,
                    legajo != null ? legajo.trim() : null,
                    correlationId
            ));
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_CORRELATION_ID);
        }
    }

    private String resolveCorrelationId(HttpServletRequest request) {
        String incoming = request.getHeader(HEADER_CORRELATION_ID);
        return StringUtils.hasText(incoming) ? incoming.trim() : UUID.randomUUID().toString();
    }

    private void writeError(
            HttpServletResponse response,
            HttpStatus status,
            String errorCode,
            String message,
            String correlationId
    ) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status.value());
        body.put("error", errorCode);
        body.put("message", message);
        body.put("correlationId", correlationId);
        body.put("timestamp", Instant.now().toString());
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
