package com.stay.provider.liteapi;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stay.provider.ProviderException;
import com.stay.provider.ProviderException.Kind;
import com.stay.provider.liteapi.LiteApiDtos.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Transport for the LiteAPI v3 sandbox: headers, pacing, bounded concurrency, error classification
 * and a capped retry budget. It only ever calls the read-only endpoints
 * {@code POST /hotels/rates}, {@code GET /data/hotels} and {@code GET /data/hotel}:
 * no prebook, book, payment or paid price-index/places endpoints.
 * Never logs the key, request/response bodies, URLs with credentials, or offer ids.
 */
public class LiteApiClient {

    private static final Logger log = LoggerFactory.getLogger(LiteApiClient.class);
    private static final int MAX_BODY_BYTES = 8 * 1024 * 1024;

    /** Injectable so tests never really sleep. */
    @FunctionalInterface
    public interface Sleeper { void sleep(long millis) throws InterruptedException; }

    private final RestClient http;
    private final ObjectMapper mapper;
    private final LiteApiProperties props;
    private final String apiKey;
    private final Sleeper sleeper;
    private final LongSupplier nanoClock;
    private final Semaphore concurrency;
    private final RequestPacer pacer;

    public LiteApiClient(RestClient http, ObjectMapper mapper, LiteApiProperties props,
                         Sleeper sleeper, LongSupplier nanoClock) {
        this.http = http;
        this.mapper = mapper;
        this.props = props;
        this.apiKey = props.sandboxKey();
        this.sleeper = sleeper;
        this.nanoClock = nanoClock;
        this.concurrency = new Semaphore(Math.max(1, props.maxConcurrentRequests()), true);
        this.pacer = new RequestPacer(props.maxRequestsPerSecond(), sleeper, nanoClock);
    }

    // ---- endpoints -------------------------------------------------------------------------------

    /** Returns null when the provider reports "no availability" (code 2001): a valid empty result. */
    RatesResponse searchRates(RatesRequest body, String corr) {
        JsonNode root = call(HttpMethod.POST, "/hotels/rates", body, corr, "rates");
        if (root == null) return null;
        if (!root.has("data")) {
            throw new ProviderException(Kind.MALFORMED, "Accommodation provider returned an unexpected response shape");
        }
        return parse(root, RatesResponse.class);
    }

    List<HotelContent> listHotels(List<String> hotelIds, int limit, String corr) {
        String ids = String.join(",", hotelIds);
        JsonNode root = call(HttpMethod.GET, "/data/hotels?hotelIds=" + enc(ids) + "&limit=" + limit
                + "&timeout=" + props.upstreamTimeoutSeconds(), null, corr, "hotels");
        if (root == null) return List.of();
        HotelListResponse r = parse(root, HotelListResponse.class);
        return r.data() == null ? List.of() : r.data();
    }

    Optional<HotelContent> hotelDetail(String hotelId, String corr) {
        JsonNode root = call(HttpMethod.GET, "/data/hotel?hotelId=" + enc(hotelId)
                + "&timeout=" + props.upstreamTimeoutSeconds(), null, corr, "hotel");
        if (root == null) return Optional.empty();
        return Optional.ofNullable(parse(root, HotelDetailResponse.class).data());
    }

    // ---- request execution with a capped retry budget ----------------------------------------------

    private JsonNode call(HttpMethod method, String pathAndQuery, Object body, String corr, String op) {
        long start = nanoClock.getAsLong();
        long deadline = start + TimeUnit.MILLISECONDS.toNanos(props.totalDeadlineMs());
        int attempt = 0;
        while (true) {
            attempt++;
            long t0 = nanoClock.getAsLong();
            Raw raw = null;
            ProviderException failure;
            try {
                raw = send(method, pathAndQuery, body);
                JsonNode result = interpret(raw);
                log.info("event=liteapi_call corr={} op={} status={} latencyMs={} attempt={}",
                        corr, op, raw.status, ms(nanoClock.getAsLong() - t0), attempt);
                return result;
            } catch (ProviderException e) {
                failure = e;
                log.warn("event=liteapi_call_failed corr={} op={} status={} kind={} latencyMs={} attempt={}",
                        corr, op, raw == null ? "n/a" : raw.status, e.getKind(),
                        ms(nanoClock.getAsLong() - t0), attempt);
            }

            boolean retryable = failure.getKind().retryable;
            if (!retryable || attempt > props.maxRetries()) throw failure;

            long waitMs = backoffMs(raw, attempt);
            long remainingMs = ms(deadline - nanoClock.getAsLong());
            // never retry after a client-side timeout (budget is spent) or when the deadline cannot fit it
            if (failure.getKind() == Kind.TIMEOUT || waitMs >= remainingMs) throw failure;
            try {
                sleeper.sleep(waitMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw failure;
            }
        }
    }

    private long backoffMs(Raw raw, int attempt) {
        long jitter = ThreadLocalRandom.current().nextLong(0, 150);
        long base = 250L * attempt;
        if (raw != null && raw.retryAfterSeconds != null) {
            base = Math.max(base, raw.retryAfterSeconds * 1000L);
        }
        return Math.min(base, props.maxRetryAfterMs()) + jitter;
    }

    private Raw send(HttpMethod method, String pathAndQuery, Object body) {
        boolean acquired = false;
        try {
            acquired = concurrency.tryAcquire(props.totalDeadlineMs(), TimeUnit.MILLISECONDS);
            if (!acquired) throw new ProviderException(Kind.RATE_LIMITED, "Accommodation provider is busy");
            pacer.acquire();
            RestClient.RequestBodySpec spec = http.method(method)
                    .uri(java.net.URI.create(props.normalizedBaseUrl() + pathAndQuery))
                    .header("X-API-Key", apiKey)
                    .accept(MediaType.APPLICATION_JSON);
            if (body != null) {
                spec = spec.contentType(MediaType.APPLICATION_JSON).body(body);
            }
            return spec.exchange((req, res) -> {
                byte[] bytes = res.getBody().readNBytes(MAX_BODY_BYTES + 1);
                if (bytes.length > MAX_BODY_BYTES) {
                    throw new ProviderException(Kind.MALFORMED, "Accommodation provider response too large");
                }
                String retryAfter = res.getHeaders().getFirst("Retry-After");
                return new Raw(res.getStatusCode().value(), new String(bytes, java.nio.charset.StandardCharsets.UTF_8),
                        parseRetryAfter(retryAfter));
            });
        } catch (ProviderException e) {
            throw e;
        } catch (ResourceAccessException e) {
            if (isTimeout(e)) throw new ProviderException(Kind.TIMEOUT, "Accommodation provider timed out");
            throw new ProviderException(Kind.NETWORK, "Could not reach accommodation provider");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ProviderException(Kind.NETWORK, "Interrupted while calling accommodation provider");
        } catch (RuntimeException e) {
            // Spring wraps IO errors raised inside exchange() in various ways; never leak their text.
            if (e.getCause() instanceof IOException io) {
                throw new ProviderException(isTimeout(io) ? Kind.TIMEOUT : Kind.NETWORK,
                        "Could not reach accommodation provider");
            }
            throw new ProviderException(Kind.NETWORK, "Accommodation provider call failed");
        } finally {
            if (acquired) concurrency.release();
        }
    }

    /**
     * Maps status + body to success (root node), valid-empty (null) or a classified ProviderException.
     * Error handling keys on the numeric error code, never on message text, and treats an HTTP 200 carrying
     * an error envelope as a failure.
     */
    private JsonNode interpret(Raw raw) {
        JsonNode root = null;
        if (raw.body != null && !raw.body.isBlank()) {
            try {
                root = mapper.readTree(raw.body);
            } catch (JsonProcessingException e) {
                root = null;
            }
        }

        int code = -1;
        if (root != null && root.isObject()) {
            JsonNode err = root.get("error");
            if (err != null && err.isObject()) {
                code = codeOf(err.get("code"));
            } else if (root.has("code")) {
                code = codeOf(root.get("code"));   // e.g. 429 body: {"code":429,...}
            }
        }

        int status = raw.status;
        boolean hasErrorEnvelope = root != null && root.isObject() && root.get("error") != null
                && !root.get("error").isNull();

        if (code == 2001) return null;                                  // no availability: valid empty
        if (status == 401 || status == 403 || code == 401 || code == 403) {
            throw new ProviderException(Kind.AUTH, "Accommodation provider rejected the API credentials");
        }
        if (status == 429 || code == 429) {
            throw new ProviderException(Kind.RATE_LIMITED, "Accommodation provider rate limit reached");
        }
        if (code == 4011 || status == 408 || status >= 500) {
            throw new ProviderException(Kind.UPSTREAM_ERROR, "Accommodation provider is temporarily unavailable");
        }
        if (status >= 400 || code == 4000 || code == 4002 || code == 40020) {
            throw new ProviderException(Kind.REJECTED, "Accommodation provider rejected the search");
        }
        if (hasErrorEnvelope) {
            // HTTP 200 + unknown error code: fail, do not guess it means "empty".
            throw new ProviderException(Kind.UPSTREAM_ERROR, "Accommodation provider reported an error");
        }
        if (root == null || !root.isObject()) {
            throw new ProviderException(Kind.MALFORMED, "Accommodation provider returned an unreadable response");
        }
        JsonNode sandbox = root.get("sandbox");
        if (sandbox != null && sandbox.isBoolean() && !sandbox.asBoolean()) {
            throw new ProviderException(Kind.NOT_SANDBOX,
                    "Accommodation provider responded from a non-sandbox environment; refusing to use it");
        }
        return root;
    }

    private <T> T parse(JsonNode root, Class<T> type) {
        try {
            return mapper.treeToValue(root, type);
        } catch (JsonProcessingException e) {
            throw new ProviderException(Kind.MALFORMED, "Accommodation provider returned an unexpected response shape");
        }
    }

    private static int codeOf(JsonNode n) {
        if (n == null || n.isNull()) return -1;
        if (n.isNumber()) return n.asInt();
        try { return Integer.parseInt(n.asText().trim()); } catch (NumberFormatException e) { return -1; }
    }

    private static Long parseRetryAfter(String header) {
        if (header == null) return null;
        try {
            long s = Long.parseLong(header.trim());
            return s >= 0 ? s : null;
        } catch (NumberFormatException e) {
            return null; // HTTP-date form is ignored; backoff applies
        }
    }

    private static boolean isTimeout(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (c instanceof SocketTimeoutException || c instanceof HttpTimeoutException) return true;
        }
        return false;
    }

    private static String enc(String s) {
        return java.net.URLEncoder.encode(s, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static long ms(long nanos) {
        return TimeUnit.NANOSECONDS.toMillis(nanos);
    }

    private record Raw(int status, String body, Long retryAfterSeconds) {}
}
