package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestLocks;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.reference.service.PolicyVersionService;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.ConsentKind;
import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;
import io.github.samitovaekaterina.ilp.users.model.RegistrationRole;
import io.github.samitovaekaterina.ilp.users.repository.AppUserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Two requests at once are played by two threads: the first stops in the middle of its operation on purpose. That the
 * second waits is told by the database itself, not by a time: a lock it has asked for and not got yet.
 */
class AccountRowLockIT extends IntegrationTestBase {

    private static final String EMAIL = "dana@account-row-lock.test";

    private static final Instant MOMENT = Instant.parse("2026-12-08T10:00:00Z");

    @Autowired
    private PolicyVersionService policyVersions;

    @Autowired
    private Accounts accounts;

    @Autowired
    private OneTimeLinks oneTimeLinks;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TestLocks locks;

    private AppUser dana;

    @BeforeEach
    void anAccountExists() {
        locks = new TestLocks(transactionManager);
        dana = accounts.create(anAdult(), List.of(ConsentKind.MAIN), idOfThePolicy(), MOMENT);
    }

    @AfterEach
    void removeTheAccountAndStopTheThreads() {
        locks.close();
        asOwner().update("DELETE FROM core.app_user WHERE email = ?", EMAIL);
    }

    @Test
    void aChangeOfAnAccountWaitsForTheChangeBeforeItAndNeitherLosesWhatTheOtherHasWritten() throws Exception {
        Long id = dana.getId();
        String session = SignInMark.of(dana);
        Future<?> first = locks.holdTheRowAfter(
                () -> appUserRepository.lockById(id).orElseThrow().startTeaching());

        Future<?> second = locks.meanwhile(() -> accounts.changeProfile(id, session, "Dana", null, null));

        // The second change stands at the locked row: it has not read the account yet, so it holds no old data.
        locks.waitUntilWaiting(1);
        assertThat(second).isNotDone();
        locks.letTheFirstFinish();
        first.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
        second.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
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
        Future<?> first = locks.holdTheRowAfter(
                () -> appUserRepository.lockById(id).orElseThrow().changePasswordHash("the-new-hash"));

        Future<?> second = locks.meanwhile(() -> accounts.changeProfile(id, letInByTheOldPassword, "Dana", null, null));

        locks.waitUntilWaiting(1);
        assertThat(second).isNotDone();
        locks.letTheFirstFinish();
        first.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
        // The mark is compared with the row read after the wait: the new password is seen, the session is behind.
        assertThatThrownBy(() -> second.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS))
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
        Future<?> first = locks.holdTheRowAfter(
                () -> oneTimeLinks.issue(dana, LinkPurpose.EMAIL_CONFIRMATION, Duration.ofHours(1)));

        Future<String> second = locks.meanwhile(() -> oneTimeLinks
                .issue(dana, LinkPurpose.EMAIL_CONFIRMATION, Duration.ofHours(1))
                .value());

        locks.waitUntilWaiting(1);
        assertThat(second).isNotDone();
        locks.letTheFirstFinish();
        first.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
        String valueOfTheSecond = second.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS);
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

    // The version in force, as registration takes it: a new version of the policy does not break the test.
    private Long idOfThePolicy() {
        return policyVersions.findCurrentInfo().id();
    }
}
