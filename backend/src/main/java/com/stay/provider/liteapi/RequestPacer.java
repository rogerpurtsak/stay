package com.stay.provider.liteapi;

import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** Conservative shared limiter: spaces request starts at least 1/rps apart (sandbox limit is 5/s). */
class RequestPacer {

    private final long intervalNanos;
    private final LiteApiClient.Sleeper sleeper;
    private final LongSupplier nanoClock;
    private long nextSlot;

    RequestPacer(int requestsPerSecond, LiteApiClient.Sleeper sleeper, LongSupplier nanoClock) {
        this.intervalNanos = TimeUnit.SECONDS.toNanos(1) / Math.max(1, requestsPerSecond);
        this.sleeper = sleeper;
        this.nanoClock = nanoClock;
        this.nextSlot = nanoClock.getAsLong();
    }

    void acquire() throws InterruptedException {
        long wait;
        synchronized (this) {
            long now = nanoClock.getAsLong();
            long slot = Math.max(now, nextSlot);
            nextSlot = slot + intervalNanos;
            wait = slot - now;
        }
        if (wait > 0) sleeper.sleep(TimeUnit.NANOSECONDS.toMillis(wait) + 1);
    }
}
