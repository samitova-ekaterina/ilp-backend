package io.github.samitovaekaterina.ilp.common.time;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** A clock for fast tests: it stands still until the test moves it. */
public final class TestClock extends Clock {

    private Instant now;

    private Runnable atEachReading = () -> {};

    public TestClock(Instant start) {
        this.now = start;
    }

    public void advance(Duration time) {
        now = now.plus(time);
    }

    /** Set by a test of the order of steps: what the test notes each time the time is read. */
    public void onEachReading(Runnable note) {
        atEachReading = note;
    }

    @Override
    public Instant instant() {
        atEachReading.run();
        return now;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }
}
