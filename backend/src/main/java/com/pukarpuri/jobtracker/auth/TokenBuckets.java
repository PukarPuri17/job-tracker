package com.pukarpuri.jobtracker.auth;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * One token bucket per key: holds up to {@code capacity} tokens, regains one every {@code refillNanos}, and each
 * request spends one. Allows short bursts but caps the sustained rate. Keys are kept in an LRU map of bounded size,
 * so a flood of random keys (made-up emails) cannot grow memory without limit.
 *
 * shortcut: state lives in this JVM, so two app instances each allow the full rate; move to Redis or the database
 * when the app runs on more than one instance.
 */
final class TokenBuckets {

    private record Bucket(double tokens, long updatedAt) { }

    private final int capacity;
    private final long refillNanos;
    private final LongSupplier clock;
    private final Map<String, Bucket> buckets;

    TokenBuckets(int capacity, long refillNanos, int maxKeys, LongSupplier nanoClock) {
        this.capacity = capacity;
        this.refillNanos = refillNanos;
        this.clock = nanoClock;
        this.buckets = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Bucket> eldest) {
                return size() > maxKeys;
            }
        };
    }

    /** Spends a token for this key. Returns 0 if allowed, otherwise the nanoseconds until a token is available. */
    synchronized long tryConsume(String key) {
        long now = clock.getAsLong();
        Bucket b = buckets.get(key);
        double tokens = b == null ? capacity
                : Math.min(capacity, b.tokens() + (double) (now - b.updatedAt()) / refillNanos);
        if (tokens >= 1) {
            buckets.put(key, new Bucket(tokens - 1, now));
            return 0;
        }
        buckets.put(key, new Bucket(tokens, now));
        return (long) Math.ceil((1 - tokens) * refillNanos);
    }

    synchronized void clear() {
        buckets.clear();
    }
}
