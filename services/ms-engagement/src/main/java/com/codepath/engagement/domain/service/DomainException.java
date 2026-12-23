package com.codepath.engagement.domain.service;

import org.springframework.http.HttpStatus;

public class DomainException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;

    public DomainException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public static DomainException badRequest(String errorCode, String message) {
        return new DomainException(HttpStatus.BAD_REQUEST, errorCode, message);
    }

    public static DomainException forbidden(String errorCode, String message) {
        return new DomainException(HttpStatus.FORBIDDEN, errorCode, message);
    }

    public static DomainException notFound(String errorCode, String message) {
        return new DomainException(HttpStatus.NOT_FOUND, errorCode, message);
    }

    public static DomainException conflict(String errorCode, String message) {
        return new DomainException(HttpStatus.CONFLICT, errorCode, message);
    }

    public static DomainException unprocessableEntity(String errorCode, String message) {
        return new DomainException(HttpStatus.UNPROCESSABLE_ENTITY, errorCode, message);
    }

    public static DomainException serviceUnavailable(String errorCode, String message) {
        return new DomainException(HttpStatus.SERVICE_UNAVAILABLE, errorCode, message);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
