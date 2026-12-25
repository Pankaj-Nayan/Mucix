package com.mucix.mucix_backend.practice.entity;

public enum PracticeStatus {
    /** Created, no recording saved yet. */
    ACTIVE,
    /** A recording has been saved; it can be replaced or evaluated. */
    RECORDED,
    COMPLETED,
    CANCELLED;

    public boolean isOpen() {
        return this == ACTIVE || this == RECORDED;
    }
}
