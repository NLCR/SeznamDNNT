package cz.inovatika.sdnnt.openapi.endpoints.api.impl;

import java.util.LinkedHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

final class ClientRequestRateLimiter {
    private static final int MAX_TRACKED_CLIENTS = 10_000;

    private final double tokensPerNanosecond;
    private final int burst;
    private final LongSupplier nanoTime;
    private final LinkedHashMap<String, Bucket> clients = new LinkedHashMap<>(16, 0.75f, true);
    private final Bucket overflow;

    ClientRequestRateLimiter(int requestsPerMinute, int burst, LongSupplier nanoTime) {
        this.tokensPerNanosecond = (double) requestsPerMinute / TimeUnit.MINUTES.toNanos(1);
        this.burst = burst;
        this.nanoTime = nanoTime;
        this.overflow = new Bucket(nanoTime.getAsLong());
    }

    /** Returns zero on admission or the time until a request can be retried, in seconds. */
    synchronized long retryAfterSeconds(String client) {
        long now = nanoTime.getAsLong();
        Bucket bucket = clients.get(client);
        if (bucket == null) {
            if (clients.size() == MAX_TRACKED_CLIENTS) {
                var oldest = clients.firstEntry();
                if (oldest.getValue().availableTokens(now) < burst) {
                    // Bound memory and give untracked clients a shared budget until a slot is free.
                    return overflow.take(now);
                }
                clients.pollFirstEntry();
            }
            bucket = new Bucket(now);
            clients.put(client, bucket);
        }
        return bucket.take(now);
    }

    private final class Bucket {
        private double tokens = burst;
        private long updatedAt;

        private Bucket(long now) {
            this.updatedAt = now;
        }

        private double availableTokens(long now) {
            return Math.min(burst, tokens + (now - updatedAt) * tokensPerNanosecond);
        }

        private long take(long now) {
            tokens = availableTokens(now);
            updatedAt = now;
            if (tokens >= 1) {
                tokens--;
                return 0;
            }
            double secondsUntilNextToken = (1 - tokens) / (tokensPerNanosecond * TimeUnit.SECONDS.toNanos(1));
            return Math.max(1, (long) Math.ceil(secondsUntilNextToken));
        }
    }
}
