package com.stay.provider.liteapi;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.util.Set;

/** Bound from {@code liteapi.*}. The sandbox key is server-side only and redacted from toString(). */
@ConfigurationProperties(prefix = "liteapi")
public record LiteApiProperties(
        String sandboxKey,
        String baseUrl,
        String currency,
        String guestNationality,
        int searchLimit,
        int connectTimeoutMs,
        int upstreamTimeoutSeconds,
        int readTimeoutMs,
        int totalDeadlineMs,
        int maxRetries,
        int maxRetryAfterMs,
        int maxRequestsPerSecond,
        int maxConcurrentRequests,
        int maxDetailLookups,
        int quoteTtlSeconds,
        int maxImages) {

    public static final String DEFAULT_BASE_URL = "https://api.liteapi.travel/v3.0";
    private static final Set<String> LOOPBACK = Set.of("localhost", "127.0.0.1", "[::1]", "::1");

    /** Fails startup with an actionable message. Never includes the key. */
    public void validateForSandbox() {
        if (sandboxKey == null || sandboxKey.isBlank()) {
            throw new IllegalStateException(
                    "STAY_PROVIDER=liteapi-sandbox requires LITEAPI_SANDBOX_KEY to be set "
                            + "(get one at https://connect.nuitee.com/ -> Developer tools -> API Keys). "
                            + "Use STAY_PROVIDER=mock to run offline.");
        }
        if (currency == null || !currency.matches("[A-Za-z]{3}")) {
            throw new IllegalStateException("LITEAPI_CURRENCY must be a 3-letter ISO currency code");
        }
        if (guestNationality == null || !guestNationality.matches("[A-Za-z]{2}")) {
            throw new IllegalStateException("LITEAPI_GUEST_NATIONALITY must be a 2-letter ISO country code");
        }
        if (searchLimit < 1 || searchLimit > 100) {
            throw new IllegalStateException("LITEAPI_SEARCH_LIMIT must be between 1 and 100");
        }
        if (maxRequestsPerSecond < 1 || maxRequestsPerSecond > 5) {
            throw new IllegalStateException("liteapi.max-requests-per-second must be 1..5 (sandbox limit is 5/s)");
        }
        validateBaseUrl();
    }

    /** The key is only ever sent to the documented host, or to a loopback stub for local tests. */
    private void validateBaseUrl() {
        if (DEFAULT_BASE_URL.equals(stripTrailingSlash(baseUrl))) return;
        URI uri;
        try {
            uri = URI.create(baseUrl);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("LITEAPI_BASE_URL is not a valid URL");
        }
        if (uri.getHost() == null || !LOOPBACK.contains(uri.getHost())) {
            throw new IllegalStateException(
                    "LITEAPI_BASE_URL may only be overridden with a loopback address (local test stub); "
                            + "the sandbox key is never sent to other hosts");
        }
    }

    public String normalizedBaseUrl() {
        return stripTrailingSlash(baseUrl);
    }

    private static String stripTrailingSlash(String s) {
        return s != null && s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    @Override
    public String toString() {
        return "LiteApiProperties[baseUrl=" + baseUrl + ", currency=" + currency
                + ", guestNationality=" + guestNationality + ", sandboxKey=<redacted>]";
    }
}
