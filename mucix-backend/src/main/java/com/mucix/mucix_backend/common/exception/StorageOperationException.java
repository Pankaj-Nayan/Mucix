package com.mucix.mucix_backend.common.exception;

/**
 * Thrown when reading or writing audio files fails.
 */
public class StorageOperationException extends RuntimeException {

    public StorageOperationException(String message) {
        super(message);
    }

    public StorageOperationException(String message, Throwable cause) {
        super(message, cause);
    }
}
