package com.pukarpuri.jobtracker.auth;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Slows down password guessing.
 * Per email: 5 attempts, then one more a minute, so one account cannot be brute-forced from many addresses.
 * Per client IP: 30 attempts, then one every 2 seconds, so one client cannot spray guesses across many accounts.
 *
 * shortcut: the IP comes from X-Forwarded-For (server.forward-headers-strategy), which a client can fake when the
 * proxy appends rather than replaces it; the per-email limit does not depend on it.
 */
@Component
public class LoginRateLimiter {

    private static final int MAX_KEYS = 100_000;

    private final TokenBuckets byEmail;
    private final TokenBuckets byIp;
    private final MeterRegistry metrics;

    @Autowired
    public LoginRateLimiter(MeterRegistry metrics) {
        this(metrics, System::nanoTime);
    }

    LoginRateLimiter(MeterRegistry metrics, LongSupplier nanoClock) {
        this.metrics = metrics;
        this.byEmail = new TokenBuckets(5, TimeUnit.MINUTES.toNanos(1), MAX_KEYS, nanoClock);
        this.byIp = new TokenBuckets(30, TimeUnit.SECONDS.toNanos(2), MAX_KEYS, nanoClock);
    }

    /** Throws RateLimitedException when over either limit. Pass a null email for registration. */
    public void check(String ip, String email) {
        long wait = byIp.tryConsume(ip);
        if (wait == 0 && email != null) {
            wait = byEmail.tryConsume(email);
        }
        if (wait > 0) {
            metrics.counter("auth.attempts", "outcome", "rate_limited").increment();
            throw new RateLimitedException(Math.max(1, TimeUnit.NANOSECONDS.toSeconds(wait + 999_999_999)));
        }
    }

    /** For tests, which share one application context. */
    public void clear() {
        byEmail.clear();
        byIp.clear();
    }
}
