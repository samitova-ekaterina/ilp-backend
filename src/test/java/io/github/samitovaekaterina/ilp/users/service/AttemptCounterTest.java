package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.users.TestAttempts;
import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import io.github.samitovaekaterina.ilp.users.model.FailedAttempt;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AttemptCounterTest {

    private static final String ADDRESS = "anna@example.com";

    private final TestClock clock = new TestClock(Instant.parse("2026-12-04T10:00:00Z"));

    private final TestAttempts attempts = new TestAttempts();

    private final AttemptCounter counter = attempts.counter(clock);

    @Test
    void theFirstThreeAttemptsAreLetThroughAndCounted() {
        assertThat(counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS)).isEmpty();
        assertThat(counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS)).isEmpty();
        assertThat(counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS)).isEmpty();

        assertThat(attempts.rows).hasSize(1);
        assertThat(attempts.rows.get(0).getFailures()).isEqualTo(3);
    }

    @Test
    void afterTheThirdAttemptTheNextOneIsToldToWaitAMinuteAndIsNotCounted() {
        attempt(3);

        assertThat(counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS)).contains(Duration.ofSeconds(60));
        assertThat(attempts.rows.get(0).getFailures()).isEqualTo(3);
    }

    @Test
    void theTimeToWaitShrinksAsThePausePasses() {
        attempt(3);
        clock.advance(Duration.ofSeconds(20));

        assertThat(counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS)).contains(Duration.ofSeconds(40));
    }

    @Test
    void atTheMomentThePauseEndsTheNextAttemptIsLetThroughAndBringsAPauseTwiceAsLong() {
        attempt(3);
        clock.advance(Duration.ofSeconds(60));

        assertThat(counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS)).isEmpty();
        assertThat(counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS)).contains(Duration.ofSeconds(120));
        assertThat(attempts.rows.get(0).getFailures()).isEqualTo(4);
    }

    @Test
    void anotherAddressAndAnotherKindOfAttemptHaveCountsOfTheirOwn() {
        attempt(3);

        assertThat(counter.tryAttempt(AttemptKind.SIGN_IN, "boris@example.com")).isEmpty();
        assertThat(counter.tryAttempt(AttemptKind.REGISTRATION, ADDRESS)).isEmpty();
        assertThat(attempts.rows).hasSize(3);
    }

    @Test
    void theAddressIsStoredAsItsHashAndNotAsItIs() {
        counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS);

        assertThat(ReflectionTestUtils.getField(attempts.rows.get(0), "subjectHash"))
                .isEqualTo(Sha256.hex(ADDRESS));
    }

    @Test
    void aRowAddedByAnotherRequestAtTheSameMomentIsFoundAndCountedOn() {
        attempts.rowOfAnotherRequest = rowWithFailures(1);

        assertThat(counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS)).isEmpty();

        assertThat(attempts.rows).hasSize(1);
        assertThat(attempts.rows.get(0).getFailures()).isEqualTo(2);
    }

    @Test
    void aPauseSetByAnotherRequestAtTheSameMomentIsKept() {
        attempts.rowOfAnotherRequest = rowWithFailures(3);

        assertThat(counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS)).contains(Duration.ofSeconds(60));
    }

    @Test
    void forgettingAnAddressRemovesItsCountOfThatKindAndNoOther() {
        attempt(2);
        counter.tryAttempt(AttemptKind.REGISTRATION, ADDRESS);
        counter.tryAttempt(AttemptKind.SIGN_IN, "boris@example.com");

        counter.forget(AttemptKind.SIGN_IN, ADDRESS);

        assertThat(attempts.rows).hasSize(2);
        attempt(3);
        assertThat(counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS)).contains(Duration.ofSeconds(60));
    }

    @Test
    void anAddressWithoutFailuresForADayStartsItsCountAnew() {
        attempt(3);
        clock.advance(TestAttempts.FORGET_AFTER.plusSeconds(1));

        counter.forgetOld();

        assertThat(attempts.rows).isEmpty();
        attempt(3);
        assertThat(attempts.rows.get(0).getFailures()).isEqualTo(3);
    }

    @Test
    void anAddressWithAFailureDuringTheLastDayKeepsItsCount() {
        attempt(3);
        clock.advance(TestAttempts.FORGET_AFTER.minusSeconds(1));

        counter.forgetOld();

        assertThat(attempts.rows).hasSize(1);
        assertThat(counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS)).isEmpty();
        assertThat(attempts.rows.get(0).getFailures()).isEqualTo(4);
    }

    @Test
    void aCountOlderThanADayStartsAnewAlsoBeforeTheCleanUpHasRun() {
        attempt(3);
        clock.advance(TestAttempts.FORGET_AFTER.plusMillis(1));

        assertThat(counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS)).isEmpty();

        assertThat(attempts.rows).hasSize(1);
        assertThat(attempts.rows.get(0).getFailures()).isEqualTo(1);
        assertThat(attempts.rows.get(0).getPausedUntil()).isNull();
    }

    @Test
    void aCountExactlyADayOldIsKeptAsTheCleanUpWouldKeepIt() {
        attempt(3);
        clock.advance(TestAttempts.FORGET_AFTER);

        counter.forgetOld();
        assertThat(counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS)).isEmpty();

        assertThat(attempts.rows.get(0).getFailures()).isEqualTo(4);
        assertThat(attempts.rows.get(0).getPausedUntil())
                .isEqualTo(clock.instant().plusSeconds(120));
    }

    @Test
    void theClockIsReadOnlyAfterTheRowIsReadUnderItsLock() {
        // The locked readings there were each time the clock was asked: a moment read before the wait would be stale.
        List<Integer> readingsAtEachClockReading = new ArrayList<>();
        clock.onEachReading(() -> readingsAtEachClockReading.add(attempts.lockedReads));

        attempt(3);
        // The fourth attempt is told to wait: the time it is told is read after the wait as well.
        counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS);

        assertThat(readingsAtEachClockReading).containsExactly(1, 2, 3, 4);
    }

    private void attempt(int times) {
        for (int time = 0; time < times; time++) {
            counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS);
        }
    }

    // A row as another request would have left it at this moment: with the pause the rule gives for its failures.
    private FailedAttempt rowWithFailures(int failures) {
        FailedAttempt row = new FailedAttempt(AttemptKind.SIGN_IN, Sha256.hex(ADDRESS));
        for (int failure = 1; failure <= failures; failure++) {
            row.count(clock.instant(), PauseRule.after(failure));
        }
        return row;
    }
}
