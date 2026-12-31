package com.stay.trips;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Hard-deletes trips that were soft-deleted more than {@code stay.trips.deleted-retention-days} ago.
 * ON DELETE CASCADE removes their members, votes, deck, matches, added items and change log.
 * After the purge an old invite code is simply unknown (404).
 */
@Component
public class TripPurgeJob {

    private static final Logger log = LoggerFactory.getLogger(TripPurgeJob.class);

    private final JdbcClient jdbc;
    private final int retentionDays;

    public TripPurgeJob(JdbcClient jdbc, @Value("${stay.trips.deleted-retention-days:30}") int retentionDays) {
        this.jdbc = jdbc;
        this.retentionDays = Math.max(0, retentionDays);
    }

    @Scheduled(initialDelayString = "${stay.trips.purge-initial-delay-ms:600000}",
               fixedDelayString = "${stay.trips.purge-interval-ms:21600000}")
    public int purge() {
        int purged = jdbc.sql("DELETE FROM trips WHERE deleted_at IS NOT NULL AND deleted_at < now() - make_interval(days => :d)")
                .param("d", retentionDays).update();
        if (purged > 0) log.info("event=trips_purged count={} retentionDays={}", purged, retentionDays);
        return purged;
    }
}
