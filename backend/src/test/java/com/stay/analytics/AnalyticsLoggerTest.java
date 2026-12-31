package com.stay.analytics;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static com.stay.analytics.AnalyticsLogger.fields;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnalyticsLoggerTest {

    private final AnalyticsLogger analytics =
            new AnalyticsLogger(Clock.fixed(Instant.parse("2026-03-01T12:00:00Z"), ZoneOffset.UTC));
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(AnalyticsLogger.LOGGER_NAME);

    @BeforeEach
    void attach() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detach() {
        logger.detachAppender(appender);
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    void writesOneTypedJsonLineAtInfo() throws Exception {
        UUID trip = UUID.randomUUID();
        analytics.emit(AnalyticsEvent.SWIPE_MADE, fields("tripId", trip, "liked", true, "count", 3, "missing", null,
                "event", "spoofed", "mode", AnalyticsEvent.LIKE_MADE));

        assertThat(appender.list).hasSize(1);
        ILoggingEvent e = appender.list.get(0);
        assertThat(e.getLevel()).isEqualTo(Level.INFO);
        assertThat(e.getLoggerName()).isEqualTo("analytics");
        JsonNode n = new ObjectMapper().readTree(e.getFormattedMessage());
        assertThat(n.get("event").asText()).isEqualTo("swipe_made");       // a field cannot overwrite the event name
        assertThat(n.get("ts").asText()).isEqualTo("2026-03-01T12:00:00Z");
        assertThat(n.get("tripId").asText()).isEqualTo(trip.toString());
        assertThat(n.get("liked").isBoolean()).isTrue();
        assertThat(n.get("count").isInt()).isTrue();
        assertThat(n.get("mode").asText()).isEqualTo("LIKE_MADE");
        assertThat(n.has("missing")).isFalse();
        assertThat(e.getFormattedMessage()).doesNotContain("\n");
    }

    @Test
    void insideATransactionTheEventWaitsForCommitAndIsDroppedOnRollback() {
        TransactionSynchronizationManager.initSynchronization();
        analytics.emit(AnalyticsEvent.TRIP_CREATED, fields("tripId", "t1"));
        assertThat(appender.list).isEmpty();
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        assertThat(appender.list).hasSize(1);
        TransactionSynchronizationManager.clearSynchronization();

        TransactionSynchronizationManager.initSynchronization();
        analytics.emit(AnalyticsEvent.TRIP_CREATED, fields("tripId", "t2"));
        TransactionSynchronizationManager.clearSynchronization();              // rolled back: afterCommit never runs
        assertThat(appender.list).hasSize(1);
    }

    @Test
    void onlyBookingClicksAreClientReportable() {
        assertThat(AnalyticsEvent.clientReportable("booking_button_clicked")).isEqualTo(AnalyticsEvent.BOOKING_BUTTON_CLICKED);
        for (AnalyticsEvent e : AnalyticsEvent.values()) {
            if (e != AnalyticsEvent.BOOKING_BUTTON_CLICKED) assertThat(AnalyticsEvent.clientReportable(e.wireName())).isNull();
        }
        assertThat(AnalyticsEvent.clientReportable(null)).isNull();
        assertThatThrownBy(() -> fields("odd")).isInstanceOf(IllegalArgumentException.class);
    }
}
