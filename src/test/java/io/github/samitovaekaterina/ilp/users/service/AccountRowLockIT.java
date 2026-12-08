package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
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
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// Two requests at once are played by two threads: the first stops in the middle of its operation on purpose.
class AccountRowLockIT extends IntegrationTestBase {

    private static final String EMAIL = "dana@account-row-lock.test";

    private static final Instant MOMENT = Instant.parse("2026-12-08T10:00:00Z");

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
        Future<?> first = threads.submit(() -> oneOperation.executeWithoutResult(operation -> {
            appUserRepository.lockById(id).orElseThrow().changePasswordHash("the-new-hash");
            waitInTheMiddle();
        }));
        assertThat(theFirstHoldsTheRow.await(10, TimeUnit.SECONDS)).isTrue();

        Future<?> second = threads.submit(() -> accounts.changeProfile(id, "Dana", null, null));

        // The second change stands at the locked row: it has not read the account yet, so it holds no old password.
        assertThatThrownBy(() -> second.get(500, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
        theFirstMayFinish.countDown();
        first.get(10, TimeUnit.SECONDS);
        second.get(10, TimeUnit.SECONDS);
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT password_hash || ' ' || display_name FROM core.app_user WHERE id = ?",
                                String.class,
                                id))
                .isEqualTo("the-new-hash Dana");
    }

    @Test
    void ofTwoRequestsForALinkAtOnceTheSecondWaitsAndOnlyItsLinkStaysInForce() throws Exception {
        Future<?> first = threads.submit(() -> oneOperation.executeWithoutResult(operation -> {
            oneTimeLinks.issue(dana, LinkPurpose.EMAIL_CONFIRMATION, Duration.ofHours(1));
            waitInTheMiddle();
        }));
        assertThat(theFirstHoldsTheRow.await(10, TimeUnit.SECONDS)).isTrue();

        Future<String> second = threads.submit(() -> oneTimeLinks
                .issue(dana, LinkPurpose.EMAIL_CONFIRMATION, Duration.ofHours(1))
                .value());

        assertThatThrownBy(() -> second.get(500, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
        theFirstMayFinish.countDown();
        first.get(10, TimeUnit.SECONDS);
        String valueOfTheSecond = second.get(10, TimeUnit.SECONDS);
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

    // Tells the test that the row is locked and keeps the operation open until the test lets it finish.
    private void waitInTheMiddle() {
        theFirstHoldsTheRow.countDown();
        try {
            theFirstMayFinish.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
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
