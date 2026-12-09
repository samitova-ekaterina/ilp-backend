package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.Consent;
import io.github.samitovaekaterina.ilp.users.model.ConsentKind;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

class StatisticsConsentTest {

    private static final long ANNA = TestRegistration.ID_OF_THE_OWNER;

    private final TestClock clock = new TestClock(TestRegistration.NOW);

    private final TestRegistration registration = new TestRegistration();

    private final StatisticsConsent statisticsConsent = registration.statisticsConsent(clock);

    private final Accounts accounts = registration.accounts();

    private final AppUser anna = registration.alreadyRegistered("anna@example.com", TestRegistration.ID_OF_RUSSIAN);

    private final RequestSession session = registration.signedIn(ANNA);

    @Test
    void theAnswerYesGivesTheConsentToThePolicyVersionInForceAtThatMoment() {
        assertThat(accounts.hasStatisticsConsent(anna)).isFalse();

        statisticsConsent.answer(ANNA, session, true);

        assertThat(accounts.hasStatisticsConsent(anna)).isTrue();
        assertThat(registration.savedConsents).hasSize(1);
        Consent given = registration.savedConsents.get(0);
        assertThat(given.getConsentKind()).isEqualTo(ConsentKind.STATISTICS);
        assertThat(ReflectionTestUtils.getField(given, "appUser")).isSameAs(anna);
        assertThat(ReflectionTestUtils.getField(given, "givenAt")).isEqualTo(TestRegistration.NOW);
        assertThat(ReflectionTestUtils.getField(given, "policyVersionId")).isEqualTo(TestRegistration.ID_OF_THE_POLICY);
    }

    @Test
    void aSecondYesChangesNothing() {
        statisticsConsent.answer(ANNA, session, true);
        clock.advance(Duration.ofDays(1));

        statisticsConsent.answer(ANNA, session, true);

        assertThat(registration.savedConsents).hasSize(1);
        assertThat(ReflectionTestUtils.getField(registration.savedConsents.get(0), "givenAt"))
                .isEqualTo(TestRegistration.NOW);
    }

    @Test
    void theAnswerNoWithdrawsTheConsentAndItsRowStaysWithTheMomentOfTheWithdrawal() {
        statisticsConsent.answer(ANNA, session, true);
        clock.advance(Duration.ofDays(1));

        statisticsConsent.answer(ANNA, session, false);

        assertThat(accounts.hasStatisticsConsent(anna)).isFalse();
        assertThat(registration.savedConsents).hasSize(1);
        assertThat(ReflectionTestUtils.getField(registration.savedConsents.get(0), "withdrawnAt"))
                .isEqualTo(TestRegistration.NOW.plus(Duration.ofDays(1)));
    }

    @Test
    void theAnswerNoWithoutAConsentInForceAddsNoRow() {
        statisticsConsent.answer(ANNA, session, false);

        assertThat(accounts.hasStatisticsConsent(anna)).isFalse();
        assertThat(registration.savedConsents).isEmpty();
    }

    @Test
    void aConsentGivenAgainAfterAWithdrawalIsANewRowBesideTheEarlierOne() {
        statisticsConsent.answer(ANNA, session, true);
        statisticsConsent.answer(ANNA, session, false);
        clock.advance(Duration.ofDays(1));

        statisticsConsent.answer(ANNA, session, true);

        assertThat(accounts.hasStatisticsConsent(anna)).isTrue();
        assertThat(registration.savedConsents).hasSize(2);
        assertThat(ReflectionTestUtils.getField(registration.savedConsents.get(0), "withdrawnAt"))
                .isEqualTo(TestRegistration.NOW);
        assertThat(ReflectionTestUtils.getField(registration.savedConsents.get(1), "withdrawnAt"))
                .isNull();
    }

    @Test
    void theConsentOfOnePersonIsNotTheConsentOfAnother() {
        AppUser boris = registration.anotherAccount("boris@example.com");

        statisticsConsent.answer(ANNA, session, true);

        assertThat(accounts.hasStatisticsConsent(boris)).isFalse();
        statisticsConsent.answer(
                TestRegistration.ID_OF_ANOTHER_ACCOUNT,
                registration.signedIn(TestRegistration.ID_OF_ANOTHER_ACCOUNT),
                false);
        assertThat(accounts.hasStatisticsConsent(anna)).isTrue();
    }

    @Test
    void eitherAnswerClosesTheQuestionAskedAnewAfterComingOfAge() {
        ReflectionTestUtils.setField(anna, "statisticsConsentQuestionPending", true);
        statisticsConsent.answer(ANNA, session, false);
        assertThat(anna.isStatisticsConsentQuestionPending()).isFalse();
        assertThat(accounts.hasStatisticsConsent(anna)).isFalse();

        ReflectionTestUtils.setField(anna, "statisticsConsentQuestionPending", true);
        statisticsConsent.answer(ANNA, session, true);
        assertThat(anna.isStatisticsConsentQuestionPending()).isFalse();
        assertThat(accounts.hasStatisticsConsent(anna)).isTrue();
    }

    @Test
    void theSameYesFromAnotherRequestAtTheSameMomentIsNotAnError() {
        registration.anotherRequestGivesTheConsentFirst = true;

        statisticsConsent.answer(ANNA, session, true);

        assertThat(accounts.hasStatisticsConsent(anna)).isTrue();
    }

    @Test
    void anotherRefusalOfTheDatabaseIsNotSwallowed() {
        registration.theDatabaseRefusesTheConsent = true;

        assertThatThrownBy(() -> statisticsConsent.answer(ANNA, session, true))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(accounts.hasStatisticsConsent(anna)).isFalse();
    }

    @Test
    void anAnswerFromASessionLetInByThePasswordBeforeItWasChangedOnAnotherDeviceIsNotRecorded() {
        anna.changePasswordHash("hashed:the password set on another device");
        ReflectionTestUtils.setField(anna, "statisticsConsentQuestionPending", true);

        assertThatThrownBy(() -> statisticsConsent.answer(ANNA, session, true))
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));

        assertThat(registration.savedConsents).isEmpty();
        assertThat(anna.isStatisticsConsentQuestionPending()).isTrue();
    }

    @Test
    void aSessionWhoseAccountIsGoneIsNotSignedInAnyMore() {
        assertThatThrownBy(() -> statisticsConsent.answer(999L, session, true))
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    }
}
