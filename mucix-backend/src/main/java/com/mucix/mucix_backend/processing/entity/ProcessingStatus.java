package com.mucix.mucix_backend.processing.entity;

public enum ProcessingStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    FAILED;

    public boolean isActive() {
        return this == PENDING || this == PROCESSING;
    }
}
