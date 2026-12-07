package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class AccountsTest {

    private static final String EMAIL = "anna.learner@example.com";

    private final TestRegistration registration = new TestRegistration();

    private final Accounts accounts = registration.accounts();

    private final AppUser owner = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    @Test
    void anAccountIsFoundByItsNumberAndByItsAddress() {
        assertThat(accounts.findById(TestRegistration.ID_OF_THE_OWNER)).containsSame(owner);
        assertThat(accounts.findByEmail(EMAIL)).containsSame(owner);
        assertThat(accounts.findById(999L)).isEmpty();
    }

    @Test
    void aPersonUnder18IsMovedToTheAdultsAndTheStatisticsConsentIsWithdrawnAtThatMoment() {
        ReflectionTestUtils.setField(owner, "ageGroup", AgeGroup.FROM_14_TO_17);
        ReflectionTestUtils.setField(owner, "adultFrom", LocalDate.of(2026, 12, 1));

        accounts.moveToAdults(EMAIL, TestRegistration.NOW);

        assertThat(owner.getAgeGroup()).isEqualTo(AgeGroup.ADULT);
        assertThat(owner.getAdultFrom()).isNull();
        assertThat(owner.isStatisticsConsentQuestionPending()).isTrue();
        assertThat(registration.withdrawnConsents).containsExactly(EMAIL + ", STATISTICS, " + TestRegistration.NOW);
    }

    @Test
    void aSecondMoveOfTheSamePersonChangesNothingSoAnAnsweredQuestionIsNotAskedAgain() {
        // An adult already: another request has moved the person, and the question has been answered since.
        accounts.moveToAdults(EMAIL, TestRegistration.NOW);

        assertThat(owner.isStatisticsConsentQuestionPending()).isFalse();
        assertThat(registration.withdrawnConsents).isEmpty();
    }

    @Test
    void movingAnAddressWithoutAnAccountIsNotAnError() {
        accounts.moveToAdults("nobody@example.com", TestRegistration.NOW);

        assertThat(registration.withdrawnConsents).isEmpty();
    }

    @Test
    void theHashOfThePasswordIsReplacedForTheAccountWithTheAddress() {
        accounts.replacePasswordHash(EMAIL, "another-hash");
        accounts.replacePasswordHash("nobody@example.com", "a-hash-for-nobody");

        assertThat(owner.getPasswordHash()).isEqualTo("another-hash");
    }
}
