package com.armazemautonomo.web;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterTest {

    /** Relógio que o teste empurra. */
    static final class MovingClock extends Clock {
        Instant now = Instant.parse("2026-12-15T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void passaDoLimiteNaJanelaEVoltaNaSeguinte() {
        MovingClock clock = new MovingClock();
        RateLimiter limiter = new RateLimiter(2, Duration.ofMinutes(1), clock);
        assertThat(limiter.tryAcquire("a")).isTrue();
        assertThat(limiter.tryAcquire("a")).isTrue();
        assertThat(limiter.tryAcquire("a")).isFalse();
        assertThat(limiter.tryAcquire("b")).isTrue();
        clock.now = clock.now.plusSeconds(20);
        assertThat(limiter.secondsToReset("a")).isEqualTo(40);
        clock.now = clock.now.plusSeconds(40);
        assertThat(limiter.tryAcquire("a")).isTrue();
    }
}
