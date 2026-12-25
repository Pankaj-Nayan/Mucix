package com.mucix.mucix_backend.common.exception;

/**
 * Thrown when a request conflicts with the current state (duplicate email, job already running).
 */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }

    public ConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
