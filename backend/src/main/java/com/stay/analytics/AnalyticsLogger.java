package com.stay.analytics;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Writes one JSON line per analytics event at INFO on the dedicated {@code analytics} logger
 * (issue #50, option B: no schema, grep-able, ready for a log aggregator):
 * <pre>{"event":"swipe_made","ts":"2026-01-01T10:00:00Z","tripId":"…","userId":"…","stayId":"…","liked":true,"source":"MOCK"}</pre>
 * Only ids and coarse facts are logged: no names, emails, tokens, invite codes, prices or provider payloads.
 * Inside a transaction the line is written after commit, so a rolled-back action never produces an event.
 * Logging can never fail the request.
 */
@Component
public class AnalyticsLogger {

    public static final String LOGGER_NAME = "analytics";

    private static final Logger log = LoggerFactory.getLogger(LOGGER_NAME);
    private static final Logger self = LoggerFactory.getLogger(AnalyticsLogger.class);

    private final ObjectMapper json = new ObjectMapper();
    private final Clock clock;

    public AnalyticsLogger() {
        this(Clock.systemUTC());
    }

    AnalyticsLogger(Clock clock) {
        this.clock = clock;
    }

    public void emit(AnalyticsEvent event, Map<String, ?> fields) {
        String line = format(event, fields);
        if (line == null) return;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    log.info(line);
                }
            });
        } else {
            log.info(line);
        }
    }

    /** Ordered key/value pairs; unlike {@code Map.of} values may be null (they are then omitted). */
    public static Map<String, Object> fields(Object... keyValues) {
        if (keyValues.length % 2 != 0) throw new IllegalArgumentException("fields() needs key/value pairs");
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) m.put((String) keyValues[i], keyValues[i + 1]);
        return m;
    }

    String format(AnalyticsEvent event, Map<String, ?> fields) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("event", event.wireName());
        out.put("ts", clock.instant().toString());
        // nulls are omitted; UUIDs, enums etc. become strings; numbers and booleans stay typed
        fields.forEach((k, v) -> {
            if (v == null || "event".equals(k) || "ts".equals(k)) return;
            out.put(k, v instanceof Number || v instanceof Boolean ? v : v instanceof Enum<?> e ? e.name() : String.valueOf(v));
        });
        try {
            return json.writeValueAsString(out);
        } catch (JsonProcessingException e) {
            self.warn("Could not serialise analytics event {}", event.wireName());
            return null;
        }
    }
}
