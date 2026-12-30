package com.stay.provider;

import org.springframework.http.HttpStatus;

/**
 * Provider failure. The message is user-safe: it never contains upstream bodies, headers or keys.
 */
public class ProviderException extends RuntimeException {

    public enum Kind {
        /** Credentials rejected (401/403). Not retryable by the user. */
        AUTH(HttpStatus.BAD_GATEWAY, "STAY_PROVIDER_AUTH", false),
        RATE_LIMITED(HttpStatus.SERVICE_UNAVAILABLE, "STAY_PROVIDER_RATE_LIMITED", true),
        TIMEOUT(HttpStatus.SERVICE_UNAVAILABLE, "STAY_PROVIDER_UNAVAILABLE", true),
        NETWORK(HttpStatus.SERVICE_UNAVAILABLE, "STAY_PROVIDER_UNAVAILABLE", true),
        UPSTREAM_ERROR(HttpStatus.SERVICE_UNAVAILABLE, "STAY_PROVIDER_UNAVAILABLE", true),
        /** The provider rejected our request as invalid (4xx / 4000 / 4002): a bug or bad trip data. */
        REJECTED(HttpStatus.BAD_GATEWAY, "STAY_PROVIDER_REJECTED", false),
        MALFORMED(HttpStatus.BAD_GATEWAY, "STAY_PROVIDER_BAD_RESPONSE", false),
        /** Response claims to be from a non-sandbox environment. */
        NOT_SANDBOX(HttpStatus.BAD_GATEWAY, "STAY_PROVIDER_NOT_SANDBOX", false);

        public final HttpStatus status;
        public final String code;
        public final boolean retryable;

        Kind(HttpStatus status, String code, boolean retryable) {
            this.status = status;
            this.code = code;
            this.retryable = retryable;
        }
    }

    private final Kind kind;

    public ProviderException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public ProviderException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind getKind() { return kind; }
}
