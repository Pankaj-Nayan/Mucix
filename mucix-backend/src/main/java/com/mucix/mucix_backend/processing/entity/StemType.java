package com.mucix.mucix_backend.processing.entity;

import java.util.Locale;

/**
 * Stems produced by the Demucs pipeline. {@code INSTRUMENTAL} is drums + bass + other.
 */
public enum StemType {
    VOCALS,
    DRUMS,
    BASS,
    OTHER,
    INSTRUMENTAL;

    public String fileName() {
        return name().toLowerCase(Locale.ROOT) + ".wav";
    }

    public static StemType fromName(String name) {
        try {
            return StemType.valueOf(name.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown stem type: " + name);
        }
    }
}
