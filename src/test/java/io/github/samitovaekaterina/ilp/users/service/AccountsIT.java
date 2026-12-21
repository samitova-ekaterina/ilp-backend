package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.reference.service.PolicyVersionService;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.ConsentKind;
import io.github.samitovaekaterina.ilp.users.model.RegistrationRole;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.IllegalTransactionStateException;

class AccountsIT extends IntegrationTestBase {

    private static final String EMAIL = "carla@account-creation.test";

    private static final Instant MOMENT = Instant.parse("2026-12-04T10:00:00Z");

    @Autowired
    private PolicyVersionService policyVersions;

    @Autowired
    private Accounts accounts;

    @PersistenceContext
    private EntityManager entityManager;

    @AfterEach
    void removeTheAddedUser() {
        asOwner().update("DELETE FROM core.app_user WHERE email = ?", EMAIL);
    }

    @Test
    void theUserAndTheConsentsAreSavedTogetherWithTheWordsTheDatabaseExpects() {
        AppUser saved = accounts.create(
                aLearnerUnder18(), List.of(ConsentKind.MAIN, ConsentKind.STATISTICS), idOfThePolicy(), MOMENT);

        assertThat(saved.getId()).isNotNull();
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT age_group || ' ' || registration_role || ' ' || teaches || ' ' || adult_from"
                                        + " FROM core.app_user WHERE id = ?",
                                String.class,
                                saved.getId()))
                .isEqualTo("14-17 learner false 2028-06-01");
        assertThat(asOwner()
                        .queryForList(
                                "SELECT consent_kind FROM core.consent WHERE app_user_id = ? ORDER BY consent_kind",
                                String.class,
                                saved.getId()))
                .containsExactly("main", "statistics");
    }

    @Test
    void theWordsOfTheDatabaseAreReadBackAsTheValuesOfTheLists() {
        Long id = accounts.create(
                        aLearnerUnder18(), List.of(ConsentKind.MAIN, ConsentKind.STATISTICS), idOfThePolicy(), MOMENT)
                .getId();

        AppUser read = entityManager.find(AppUser.class, id);
        List<ConsentKind> kinds = entityManager
                .createQuery(
                        "select c.consentKind from Consent c where c.appUser.id = :id order by c.id", ConsentKind.class)
                .setParameter("id", id)
                .getResultList();

        assertThat(read.getAgeGroup()).isEqualTo(AgeGroup.FROM_14_TO_17);
        assertThat(read.getRegistrationRole()).isEqualTo(RegistrationRole.LEARNER);
        assertThat(read.getAdultFrom()).isEqualTo(LocalDate.of(2028, 6, 1));
        assertThat(kinds).containsExactly(ConsentKind.MAIN, ConsentKind.STATISTICS);
    }

    @Test
    void aFailureAfterTheUserIsSavedLeavesNothingInTheDatabase() {
        long noSuchPolicy = -1;

        // The user is saved first; the consent then points to a policy version that does not exist.
        assertThatThrownBy(() -> accounts.create(aLearnerUnder18(), List.of(ConsentKind.MAIN), noSuchPolicy, MOMENT))
                .isInstanceOf(DataIntegrityViolationException.class);

        Integer users =
                asOwner().queryForObject("SELECT count(*) FROM core.app_user WHERE email = ?", Integer.class, EMAIL);
        assertThat(users).isZero();
    }

    @Test
    void theErrorOfTheDatabaseAboutASecondAccountNamesTheRuleAndNotTheAddress() {
        accounts.create(aLearnerUnder18(), List.of(ConsentKind.MAIN), idOfThePolicy(), MOMENT);

        Throwable refusal = catchThrowable(
                () -> accounts.create(aLearnerUnder18(), List.of(ConsentKind.MAIN), idOfThePolicy(), MOMENT));

        assertThat(refusal).isInstanceOf(DataIntegrityViolationException.class);
        // All that a log would get of the error: the error itself and every cause of it, each with its text.
        StringWriter everything = new StringWriter();
        refusal.printStackTrace(new PrintWriter(everything));
        assertThat(everything.toString()).contains("uq_app_user__email").doesNotContain(EMAIL);
    }

    @Test
    void theHashOfThePasswordIsReplacedAndTheRestOfTheRowStays() {
        Long id = accounts.create(aLearnerUnder18(), List.of(ConsentKind.MAIN), idOfThePolicy(), MOMENT)
                .getId();

        Optional<AppUser> replaced = accounts.replacePasswordHash(id, "not-a-hash", "another-hash");

        assertThat(replaced).isPresent();
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT password_hash || ' ' || age_group || ' ' || adult_from FROM core.app_user"
                                        + " WHERE id = ?",
                                String.class,
                                id))
                .isEqualTo("another-hash 14-17 2028-06-01");
    }

    @Test
    void theHashOfThePasswordIsNotReplacedOverAHashOtherThanTheOneThatWasChecked() {
        Long id = accounts.create(aLearnerUnder18(), List.of(ConsentKind.MAIN), idOfThePolicy(), MOMENT)
                .getId();
        asOwner().update("UPDATE core.app_user SET password_hash = 'set-in-the-meantime' WHERE id = ?", id);

        Optional<AppUser> replaced = accounts.replacePasswordHash(id, "not-a-hash", "another-hash");

        assertThat(replaced).isEmpty();
        assertThat(asOwner().queryForObject("SELECT password_hash FROM core.app_user WHERE id = ?", String.class, id))
                .isEqualTo("set-in-the-meantime");
    }

    @Test
    void aChangeFromASessionLetInByTheStoredDataIsSaved() {
        AppUser carla = accounts.create(aLearnerUnder18(), List.of(ConsentKind.MAIN), idOfThePolicy(), MOMENT);

        accounts.changeProfile(carla.getId(), SignInMark.of(carla), "Carla", null, null);

        assertThat(asOwner()
                        .queryForObject(
                                "SELECT display_name FROM core.app_user WHERE id = ?", String.class, carla.getId()))
                .isEqualTo("Carla");
    }

    // Saved alone, the name could stay while the group it was sent with is refused.
    @Test
    void theNameIsSavedOnlyInsideAnOperationOfTheCaller() {
        AppUser carla = accounts.create(aLearnerUnder18(), List.of(ConsentKind.MAIN), idOfThePolicy(), MOMENT);

        assertThatThrownBy(() -> accounts.displayNameAfter(carla.getId(), SignInMark.of(carla), "Carla"))
                .isInstanceOf(IllegalTransactionStateException.class);

        assertThat(asOwner()
                        .queryForObject(
                                "SELECT display_name FROM core.app_user WHERE id = ?", String.class, carla.getId()))
                .isNull();
    }

    @Test
    void anAddressIsNotCorrectedFromASessionLetInByAPasswordTheAccountNoLongerHas() {
        AppUser carla = accounts.create(aLearnerUnder18(), List.of(ConsentKind.MAIN), idOfThePolicy(), MOMENT);
        Long id = carla.getId();
        String letInBefore = SignInMark.of(carla);
        asOwner().update("UPDATE core.app_user SET password_hash = 'set-in-the-meantime' WHERE id = ?", id);

        assertThatThrownBy(
                        () -> accounts.correctEmail(id, letInBefore, "carla.right@account-creation.test", user -> {}))
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));

        assertThat(asOwner().queryForObject("SELECT email FROM core.app_user WHERE id = ?", String.class, id))
                .isEqualTo(EMAIL);
    }

    @Test
    void replacingTheHashOfAnAccountThatIsGoneChangesNothingAndIsNotAnError() {
        Optional<AppUser> replaced = accounts.replacePasswordHash(-1L, "not-a-hash", "another-hash");

        assertThat(replaced).isEmpty();

        Integer users = asOwner()
                .queryForObject(
                        "SELECT count(*) FROM core.app_user WHERE password_hash = 'another-hash'", Integer.class);
        assertThat(users).isZero();
    }

    @Test
    void anAccountIsFoundByItsAddress() {
        accounts.create(aLearnerUnder18(), List.of(ConsentKind.MAIN), idOfThePolicy(), MOMENT);

        assertThat(accounts.findByEmail(EMAIL)).map(AppUser::getEmail).contains(EMAIL);
        assertThat(accounts.findByEmail("nobody@account-creation.test")).isEmpty();
    }

    private static AppUser aLearnerUnder18() {
        return new AppUser(
                EMAIL,
                "not-a-hash",
                idOf("core.country", "LT"),
                AgeGroup.FROM_14_TO_17,
                RegistrationRole.LEARNER,
                idOf("core.language", "en"),
                MOMENT,
                "Europe/Vilnius",
                LocalDate.of(2028, 6, 1));
    }

    private static Long idOf(String table, String code) {
        return asOwner().queryForObject("SELECT id FROM " + table + " WHERE code = ?", Long.class, code);
    }

    // The version in force, as registration takes it: a new version of the policy does not break the test.
    private Long idOfThePolicy() {
        return policyVersions.findCurrentInfo().id();
    }
}
