package com.pukarpuri.jobtracker.auth;

import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class TokenBucketsTest {

    private final AtomicLong now = new AtomicLong();
    private final long minute = TimeUnit.MINUTES.toNanos(1);

    @Test
    void allowsABurstThenOneTokenPerRefillPeriod() {
        TokenBuckets b = new TokenBuckets(3, minute, 100, now::get);
        assertThat(b.tryConsume("a")).isZero();
        assertThat(b.tryConsume("a")).isZero();
        assertThat(b.tryConsume("a")).isZero();
        assertThat(b.tryConsume("a")).isEqualTo(minute);             // empty: a full period to wait

        now.addAndGet(minute / 2);
        assertThat(b.tryConsume("a")).isEqualTo(minute / 2);         // half refilled
        now.addAndGet(minute / 2);
        assertThat(b.tryConsume("a")).isZero();
        assertThat(b.tryConsume("b")).isZero();                      // keys are independent
    }

    @Test
    void refillStopsAtCapacity() {
        TokenBuckets b = new TokenBuckets(2, minute, 100, now::get);
        b.tryConsume("a");
        now.addAndGet(10 * minute);
        assertThat(b.tryConsume("a")).isZero();
        assertThat(b.tryConsume("a")).isZero();
        assertThat(b.tryConsume("a")).isPositive();
    }

    @Test
    void forgetsTheLeastRecentlyUsedKeyBeyondTheLimit() {
        TokenBuckets b = new TokenBuckets(1, minute, 2, now::get);
        b.tryConsume("a");
        b.tryConsume("b");
        b.tryConsume("c");                                           // evicts "a"
        assertThat(b.tryConsume("a")).isZero();                      // a fresh bucket
        assertThat(b.tryConsume("c")).isPositive();
    }
}
