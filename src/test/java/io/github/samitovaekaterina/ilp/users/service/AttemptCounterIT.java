package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import io.github.samitovaekaterina.ilp.users.repository.FailedAttemptRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;

class AttemptCounterIT extends IntegrationTestBase {

    private static final String ADDRESS = "anna@attempt-counter.test";

    private static final String ADD_ROW = """
            INSERT INTO core.failed_attempt (attempt_kind, subject_hash, failures, last_failure_at)
            VALUES ('sign_in', ?, 1, now() - CAST(? AS interval))
            """;

    @Autowired
    private AttemptCounter counter;

    @Autowired
    private FailedAttemptRepository failedAttemptRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private AttemptSettings settings;

    @Autowired
    private Clock clock;

    @AfterEach
    void removeTheRows() {
        asOwner().update("DELETE FROM core.failed_attempt");
    }

    @Test
    void theCountAndThePauseAreWrittenToTheDatabaseWithTheWordsItExpects() {
        counter.tryAttempt(AttemptKind.REGISTRATION, ADDRESS);
        counter.tryAttempt(AttemptKind.REGISTRATION, ADDRESS);
        counter.tryAttempt(AttemptKind.REGISTRATION, ADDRESS);

        // The two moments are compared with each other, not with the clock of the database: the clocks may differ.
        String row = asOwner().queryForObject("""
                        SELECT attempt_kind || ' ' || failures || ' '
                               || (paused_until - last_failure_at = interval '60 seconds')
                          FROM core.failed_attempt
                        """, String.class);
        assertThat(row).isEqualTo("registration 3 true");
    }

    @Test
    void aPauseHoldsForAnotherInstanceOfTheApplicationBecauseItLiesInTheDatabase() {
        counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS);
        counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS);
        counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS);
        // A counter of its own, as a second instance or the application after a restart would have.
        AttemptCounter anotherInstance =
                new AttemptCounter(failedAttemptRepository, transactionManager, settings, clock);

        Optional<Duration> timeToWait = anotherInstance.tryAttempt(AttemptKind.SIGN_IN, ADDRESS);

        assertThat(timeToWait).isPresent();
        assertThat(timeToWait.get()).isPositive().isLessThanOrEqualTo(Duration.ofSeconds(60));
    }

    @Test
    void ofAttemptsThatComeAtTheSameMomentExactlyThreeAreLetThrough() throws Exception {
        int requests = 8;
        ExecutorService threads = Executors.newFixedThreadPool(requests);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Optional<Duration>> request = () -> {
            start.await();
            return counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS);
        };
        List<Future<Optional<Duration>>> answers = new ArrayList<>();
        for (int number = 0; number < requests; number++) {
            answers.add(threads.submit(request));
        }

        start.countDown();
        int letThrough = 0;
        for (Future<Optional<Duration>> answer : answers) {
            if (answer.get(30, TimeUnit.SECONDS).isEmpty()) {
                letThrough++;
            }
        }
        threads.shutdown();

        // Without the lock on the row several requests would read the same count and all of them would pass.
        assertThat(letThrough).isEqualTo(3);
        assertThat(asOwner().queryForObject("SELECT failures FROM core.failed_attempt", Integer.class))
                .isEqualTo(3);
    }

    @Test
    void forgettingAnAddressRemovesItsRowOfThatKindAndNoOther() {
        counter.tryAttempt(AttemptKind.SIGN_IN, ADDRESS);
        counter.tryAttempt(AttemptKind.REGISTRATION, ADDRESS);
        counter.tryAttempt(AttemptKind.SIGN_IN, "boris@attempt-counter.test");

        counter.forget(AttemptKind.SIGN_IN, ADDRESS);

        assertThat(asOwner()
                        .queryForList(
                                "SELECT attempt_kind || ' ' || subject_hash FROM core.failed_attempt ORDER BY 1",
                                String.class))
                .containsExactly(
                        "registration " + Sha256.hex(ADDRESS), "sign_in " + Sha256.hex("boris@attempt-counter.test"));
    }

    @Test
    void aRowTheCleanUpHasNotRemovedYetStartsItsCountAnewAndAFresherRowCountsOn() {
        asOwner().update(ADD_ROW, Sha256.hex("old@attempt-counter.test"), "25 hours");
        asOwner().update(ADD_ROW, Sha256.hex("fresh@attempt-counter.test"), "23 hours");

        counter.tryAttempt(AttemptKind.SIGN_IN, "old@attempt-counter.test");
        counter.tryAttempt(AttemptKind.SIGN_IN, "fresh@attempt-counter.test");

        assertThat(asOwner()
                        .queryForList(
                                "SELECT subject_hash || ' ' || failures FROM core.failed_attempt ORDER BY failures",
                                String.class))
                .containsExactly(
                        Sha256.hex("old@attempt-counter.test") + " 1", Sha256.hex("fresh@attempt-counter.test") + " 2");
    }

    @Test
    void rowsWithoutAFailureForADayAreRemovedAndFresherRowsStay() {
        asOwner().update(ADD_ROW, Sha256.hex("old@attempt-counter.test"), "25 hours");
        asOwner().update(ADD_ROW, Sha256.hex("fresh@attempt-counter.test"), "23 hours");

        counter.forgetOld();

        assertThat(asOwner().queryForList("SELECT subject_hash FROM core.failed_attempt", String.class))
                .containsExactly(Sha256.hex("fresh@attempt-counter.test"));
    }
}
