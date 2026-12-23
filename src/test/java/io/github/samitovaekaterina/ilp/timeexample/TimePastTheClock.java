package io.github.samitovaekaterina.ilp.timeexample;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.chrono.ChronoLocalDate;
import java.time.chrono.ThaiBuddhistChronology;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.Supplier;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.CurrentTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;

/** Learns the present moment in the ways that pass the common clock by: the rule must name each of them. */
// The old classes of dates are here on purpose: they are ways past the clock too.
@SuppressWarnings({"java:S2143", "java:S3252"})
public class TimePastTheClock {

    @CreationTimestamp
    Instant setAtTheCreation;

    @UpdateTimestamp
    Instant setAtEveryChange;

    @CurrentTimestamp
    Instant setByTheDatabase;

    @CreatedDate
    Instant setBySpringAtTheCreation;

    @LastModifiedDate
    Instant setBySpringAtEveryChange;

    @CreatedByAMark
    Instant setByAMarkAtTheCreation;

    @ChangedByAMark
    Instant setByAMarkAtEveryChange;

    // Hibernate reads the mark here when a class gives its values by methods and not by fields.
    @CreationTimestamp
    public Instant getSetThroughAMethod() {
        return setAtTheCreation;
    }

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

    public Calendar byACalendarThroughItsHeir() {
        return GregorianCalendar.getInstance();
    }

    public Calendar byACalendarOfACountryThroughItsHeir() {
        return GregorianCalendar.getInstance(Locale.ROOT);
    }

    public Calendar byANewCalendar() {
        return new GregorianCalendar();
    }

    public Calendar byACalendarOfAZone() {
        return new GregorianCalendar(TimeZone.getTimeZone("UTC"));
    }

    public Calendar byACalendarOfACountry() {
        return new GregorianCalendar(Locale.ROOT);
    }

    public Calendar byACalendarOfAZoneAndACountry() {
        return new GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.ROOT);
    }

    public ChronoLocalDate byAnotherChronology() {
        return ThaiBuddhistChronology.INSTANCE.dateNow();
    }

    public Calendar byAGivenDate() {
        return new GregorianCalendar(2026, Calendar.DECEMBER, 1);
    }

    public Clock byAClockOfItsOwn() {
        return Clock.system(ZoneOffset.UTC);
    }

    public Clock byAClockOfTheWorld() {
        return Clock.systemUTC();
    }

    public Clock byAClockOfTheComputer() {
        return Clock.systemDefaultZone();
    }

    public Clock byAClockThatTicksInMilliseconds() {
        return Clock.tickMillis(ZoneOffset.UTC);
    }

    public Clock byAClockThatTicksInMinutes() {
        return Clock.tickMinutes(ZoneOffset.UTC);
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
