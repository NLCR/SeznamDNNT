package cz.inovatika.sdnnt.openapi.endpoints.api.impl;

import org.junit.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.assertEquals;

public class ClientRequestRateLimiterTest {
    @Test
    public void enforcesBurstAndRefillsWithoutResettingOnRejection() {
        AtomicLong clock = new AtomicLong();
        ClientRequestRateLimiter limiter = new ClientRequestRateLimiter(120, 2, clock::get);

        assertEquals(0, limiter.retryAfterSeconds("client"));
        assertEquals(0, limiter.retryAfterSeconds("client"));
        assertEquals(1, limiter.retryAfterSeconds("client"));

        clock.addAndGet(Duration.ofMillis(250).toNanos());
        assertEquals(1, limiter.retryAfterSeconds("client"));
        assertEquals(0, limiter.retryAfterSeconds("other-client"));

        clock.addAndGet(Duration.ofMillis(250).toNanos());
        assertEquals(0, limiter.retryAfterSeconds("client"));
        assertEquals(1, limiter.retryAfterSeconds("client"));
    }

    @Test
    public void reportsRetryTimeRoundedUpToWholeSeconds() {
        AtomicLong clock = new AtomicLong();
        ClientRequestRateLimiter limiter = new ClientRequestRateLimiter(20, 1, clock::get);

        assertEquals(0, limiter.retryAfterSeconds("client"));
        assertEquals(3, limiter.retryAfterSeconds("client"));

        clock.addAndGet(Duration.ofMillis(1500).toNanos());
        assertEquals(2, limiter.retryAfterSeconds("client"));
    }
}
