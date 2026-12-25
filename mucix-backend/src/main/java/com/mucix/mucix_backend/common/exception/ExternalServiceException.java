package com.mucix.mucix_backend.common.exception;

/**
 * Thrown when the Python audio service is unreachable or returns an error.
 */
public class ExternalServiceException extends RuntimeException {

    public ExternalServiceException(String message) {
        super(message);
    }

    public ExternalServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
