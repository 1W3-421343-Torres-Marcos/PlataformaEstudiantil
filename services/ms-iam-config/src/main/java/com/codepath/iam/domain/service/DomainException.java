package com.codepath.iam.domain.service;

import org.springframework.http.HttpStatus;

/**
 * Excepciones de dominio con codigo de error estable para respuestas API e i18n.
 */
public class DomainException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;

    public DomainException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public static DomainException forbidden(String errorCode, String message) {
        return new DomainException(HttpStatus.FORBIDDEN, errorCode, message);
    }

    public static DomainException conflict(String errorCode, String message) {
        return new DomainException(HttpStatus.CONFLICT, errorCode, message);
    }

    public static DomainException notFound(String errorCode, String message) {
        return new DomainException(HttpStatus.NOT_FOUND, errorCode, message);
    }

    public static DomainException badRequest(String errorCode, String message) {
        return new DomainException(HttpStatus.BAD_REQUEST, errorCode, message);
    }
}
