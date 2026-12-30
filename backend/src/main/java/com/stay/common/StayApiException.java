package com.stay.common;

import org.springframework.http.HttpStatus;

/** Error with a stable machine-readable code, mapped to {@link ApiError} by the global handler. */
public class StayApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public StayApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() { return status; }
    public String getCode() { return code; }
}
