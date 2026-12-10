package com.codepath.academic.api;

import com.codepath.academic.domain.service.DomainException;
import com.codepath.academic.security.GatewayAuthFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(DomainException.class)
    public ResponseEntity<ErrorResponse> handleDomain(DomainException ex) {
        return build(ex.getStatus(), ex.getErrorCode(), ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        String details = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", details);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableJson(HttpMessageNotReadableException ex) {
        log.warn("Payload JSON o enum invalido en ms-academic: {}", ex.getMostSpecificCause().getMessage());
        return build(
                HttpStatus.BAD_REQUEST,
                "INVALID_REQUEST_PAYLOAD",
                "Cuerpo JSON o valor enumerado invalido en la solicitud."
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
        log.error("Error inesperado en ms-academic", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Error interno en el servicio academico.");
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status, String error, String message) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        return ResponseEntity.status(status).body(new ErrorResponse(
                status.value(),
                error,
                message,
                correlationId != null ? correlationId : "",
                Instant.now()
        ));
    }

    public record ErrorResponse(
            int status,
            String error,
            String message,
            String correlationId,
            Instant timestamp
    ) {
    }
}
