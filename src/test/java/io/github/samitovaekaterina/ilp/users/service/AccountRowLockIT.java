package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.ConsentKind;
import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;
import io.github.samitovaekaterina.ilp.users.model.RegistrationRole;
import io.github.samitovaekaterina.ilp.users.repository.AppUserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Two requests at once are played by two threads: the first stops in the middle of its operation on purpose. That the
 * second waits is told by the database itself, not by a time: a lock it has asked for and not got yet.
 */
class AccountRowLockIT extends IntegrationTestBase {

    private static final String EMAIL = "dana@account-row-lock.test";

    private static final Instant MOMENT = Instant.parse("2026-12-08T10:00:00Z");

    // Only the border of a test that has gone wrong: a test that works goes on as soon as the database tells it to.
    private static final Duration AT_MOST = Duration.ofSeconds(10);

    @Autowired
    private Accounts accounts;

    @Autowired
    private OneTimeLinks oneTimeLinks;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final ExecutorService threads = Executors.newFixedThreadPool(2);

    private final CountDownLatch theFirstHoldsTheRow = new CountDownLatch(1);

    private final CountDownLatch theFirstMayFinish = new CountDownLatch(1);

    private TransactionTemplate oneOperation;

    private AppUser dana;

    @BeforeEach
    void anAccountExists() {
        oneOperation = new TransactionTemplate(transactionManager);
        dana = accounts.create(anAdult(), List.of(ConsentKind.MAIN), idOfThePolicy(), MOMENT);
    }

    @AfterEach
    void removeTheAccountAndStopTheThreads() {
        // First of all: a thread left waiting would keep the row locked and the removal below would wait for it.
        theFirstMayFinish.countDown();
        threads.shutdownNow();
        asOwner().update("DELETE FROM core.app_user WHERE email = ?", EMAIL);
    }

    @Test
    void aChangeOfAnAccountWaitsForTheChangeBeforeItAndNeitherLosesWhatTheOtherHasWritten() throws Exception {
        Long id = dana.getId();
        String session = SignInMark.of(dana);
        Future<?> first = holdTheRowAfter(
                () -> appUserRepository.lockById(id).orElseThrow().startTeaching());

        Future<?> second = threads.submit(() -> accounts.changeProfile(id, session, "Dana", null, null));

        // The second change stands at the locked row: it has not read the account yet, so it holds no old data.
        waitUntilARequestWaitsForALock();
        assertThat(second).isNotDone();
        theFirstMayFinish.countDown();
        first.get(AT_MOST.toSeconds(), TimeUnit.SECONDS);
        second.get(AT_MOST.toSeconds(), TimeUnit.SECONDS);
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT teaches || ' ' || display_name FROM core.app_user WHERE id = ?",
                                String.class,
                                id))
                .isEqualTo("true Dana");
    }

    @Test
    void aChangeAskedForInASessionWaitsForANewPasswordAndIsThenRefusedWithoutWritingAnything() throws Exception {
        Long id = dana.getId();
        String letInByTheOldPassword = SignInMark.of(dana);
        Future<?> first = holdTheRowAfter(
                () -> appUserRepository.lockById(id).orElseThrow().changePasswordHash("the-new-hash"));

        Future<?> second = threads.submit(() -> accounts.changeProfile(id, letInByTheOldPassword, "Dana", null, null));

        waitUntilARequestWaitsForALock();
        assertThat(second).isNotDone();
        theFirstMayFinish.countDown();
        first.get(AT_MOST.toSeconds(), TimeUnit.SECONDS);
        // The mark is compared with the row read after the wait: the new password is seen, the session is behind.
        assertThatThrownBy(() -> second.get(AT_MOST.toSeconds(), TimeUnit.SECONDS))
                .cause()
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT password_hash || ' ' || coalesce(display_name, 'no name')"
                                        + " FROM core.app_user WHERE id = ?",
                                String.class,
                                id))
                .isEqualTo("the-new-hash no name");
    }

    @Test
    void ofTwoRequestsForALinkAtOnceTheSecondWaitsAndOnlyItsLinkStaysInForce() throws Exception {
        Future<?> first =
                holdTheRowAfter(() -> oneTimeLinks.issue(dana, LinkPurpose.EMAIL_CONFIRMATION, Duration.ofHours(1)));

        Future<String> second = threads.submit(() -> oneTimeLinks
                .issue(dana, LinkPurpose.EMAIL_CONFIRMATION, Duration.ofHours(1))
                .value());

        waitUntilARequestWaitsForALock();
        assertThat(second).isNotDone();
        theFirstMayFinish.countDown();
        first.get(AT_MOST.toSeconds(), TimeUnit.SECONDS);
        String valueOfTheSecond = second.get(AT_MOST.toSeconds(), TimeUnit.SECONDS);
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT count(*) || ' links, ' || count(*) FILTER (WHERE used_at IS NULL) || ' in force'"
                                        + " FROM core.one_time_link WHERE app_user_id = ?",
                                String.class,
                                dana.getId()))
                .isEqualTo("2 links, 1 in force");
        assertThat(oneTimeLinks
                        .use(valueOfTheSecond, LinkPurpose.EMAIL_CONFIRMATION)
                        .getId())
                .isEqualTo(dana.getId());
    }

    // The first request: its step locks the row, then the operation stays open until the test lets it finish.
    private Future<?> holdTheRowAfter(Runnable step) throws InterruptedException {
        Future<?> first = threads.submit(() -> oneOperation.executeWithoutResult(operation -> {
            step.run();
            waitInTheMiddle();
        }));
        assertThat(theFirstHoldsTheRow.await(AT_MOST.toSeconds(), TimeUnit.SECONDS))
                .isTrue();
        return first;
    }

    // Tells the test that the row is locked and keeps the operation open until the test lets it finish.
    private void waitInTheMiddle() {
        theFirstHoldsTheRow.countDown();
        try {
            theFirstMayFinish.await(AT_MOST.toSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // Asks the database until it shows a lock that a request has asked for and not got: that request waits.
    private static void waitUntilARequestWaitsForALock() throws InterruptedException {
        long border = System.nanoTime() + AT_MOST.toNanos();
        while (asOwner().queryForObject("SELECT count(*) FROM pg_locks WHERE NOT granted", Integer.class) == 0) {
            if (System.nanoTime() > border) {
                throw new AssertionError("No request waits for the locked row");
            }
            Thread.sleep(10);
        }
    }

    private static AppUser anAdult() {
        return new AppUser(
                EMAIL,
                "not-a-hash",
                idOf("core.country", "LT"),
                AgeGroup.ADULT,
                RegistrationRole.LEARNER,
                idOf("core.language", "en"),
                MOMENT,
                "Europe/Vilnius",
                null);
    }

    private static Long idOf(String table, String code) {
        return asOwner().queryForObject("SELECT id FROM " + table + " WHERE code = ?", Long.class, code);
    }

    private static Long idOfThePolicy() {
        return asOwner().queryForObject("SELECT id FROM core.policy_version WHERE version_number = '1.0'", Long.class);
    }
}
