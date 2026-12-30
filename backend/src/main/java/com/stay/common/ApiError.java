package com.stay.common;

import java.time.Instant;

/** {@code code} is a stable machine-readable error code (null for legacy errors). */
public record ApiError(int status, String message, Instant timestamp, String code) {
    public static ApiError of(int status, String message) {
        return new ApiError(status, message, Instant.now(), null);
    }

    public static ApiError of(int status, String message, String code) {
        return new ApiError(status, message, Instant.now(), code);
    }
}
