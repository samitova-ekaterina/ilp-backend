package io.github.samitovaekaterina.ilp.timeexample;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.function.Supplier;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.CurrentTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** Learns the present moment in the ways that pass the common clock by: the rule must name each of them. */
// The old classes of dates are here on purpose: they are ways past the clock too.
@SuppressWarnings("java:S2143")
public class TimePastTheClock {

    @CreationTimestamp
    Instant setAtTheCreation;

    @UpdateTimestamp
    Instant setAtEveryChange;

    @CurrentTimestamp
    Instant setByTheDatabase;

    public Instant byItself() {
        return Instant.now();
    }

    public LocalDate inAZone() {
        return LocalDate.now(ZoneId.of("Europe/Vilnius"));
    }

    public Supplier<Instant> byAReference() {
        return Instant::now;
    }

    public Supplier<LocalDate> insideALambda() {
        return () -> LocalDate.now().plusDays(1);
    }

    public long inMilliseconds() {
        return System.currentTimeMillis();
    }

    public Date asADate() {
        return new Date();
    }

    public Calendar byACalendar() {
        return Calendar.getInstance();
    }

    public Calendar byANewCalendar() {
        return new GregorianCalendar();
    }

    public Clock byAClockOfItsOwn() {
        return Clock.system(ZoneOffset.UTC);
    }

    public Clock byATickingClock() {
        return Clock.tickSeconds(ZoneOffset.UTC);
    }

    public InstantSource byASource() {
        return InstantSource.system();
    }

    public Instant byTheGivenClock(Clock clock) {
        // The last two only count from a moment that the clock has given.
        return Instant.now(clock).plus(Duration.ofDays(1)).minusNanos(System.nanoTime() - System.nanoTime());
    }
}
