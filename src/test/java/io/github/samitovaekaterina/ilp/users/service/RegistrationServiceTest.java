package io.github.samitovaekaterina.ilp.users.service;

import static io.github.samitovaekaterina.ilp.users.TestRegistration.NO_FAULTS_OF_THE_FORM;
import static io.github.samitovaekaterina.ilp.users.TestRegistration.validForm;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.users.TestMailTexts;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.TestRegistration.Form;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.model.Consent;
import io.github.samitovaekaterina.ilp.users.model.ConsentKind;
import io.github.samitovaekaterina.ilp.users.model.RegistrationRole;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

// The clock of these tests stands at 4 December 2026; the country is Lithuania with the age of consent 14.
class RegistrationServiceTest {

    // The address of the valid form, in the form it is stored in.
    private static final String OWNER = "anna.learner@example.com";

    private final TestRegistration registration = new TestRegistration();

    private final RegistrationService service = registration.service();

    @Test
    void anAdultLearnerGetsAnAccountWithTheDataOfTheFormAndTheMomentOfTheClock() {
        SignedInUser signedIn =
                service.register(validForm().toCommand(), NO_FAULTS_OF_THE_FORM).user();

        assertThat(registration.savedUsers).hasSize(1);
        AppUser user = registration.savedUsers.get(0);
        assertThat(user.getEmail()).isEqualTo("anna.learner@example.com");
        assertThat(user.getAgeGroup()).isEqualTo(AgeGroup.ADULT);
        assertThat(user.getRegistrationRole()).isEqualTo(RegistrationRole.LEARNER);
        assertThat(user.isTeaches()).isFalse();
        assertThat(user.isLearns()).isTrue();
        assertThat(user.getAdultFrom()).isNull();
        assertThat(field(user, "passwordHash")).isEqualTo("hashed:" + TestRegistration.GOOD_PASSWORD);
        assertThat(field(user, "countryId")).isEqualTo(TestRegistration.ID_OF_LITHUANIA);
        assertThat(field(user, "interfaceLanguageId")).isEqualTo(TestRegistration.ID_OF_RUSSIAN);
        assertThat(field(user, "timeZone")).isEqualTo("Europe/Vilnius");
        assertThat(field(user, "registeredAt")).isEqualTo(TestRegistration.NOW);
        assertThat(signedIn)
                .isEqualTo(new SignedInUser(
                        TestRegistration.ID_OF_THE_NEW_USER, "anna.learner@example.com", Set.of(Role.LEARNER)));
    }

    @Test
    void theMainConsentIsSavedWithThePolicyVersionAndTheMomentAndTheStatisticsConsentIsNotWhenNotGiven() {
        service.register(validForm().toCommand(), NO_FAULTS_OF_THE_FORM);

        assertThat(registration.savedConsents).hasSize(1);
        Consent consent = registration.savedConsents.get(0);
        assertThat(consent.getConsentKind()).isEqualTo(ConsentKind.MAIN);
        assertThat(field(consent, "appUser")).isSameAs(registration.savedUsers.get(0));
        assertThat(field(consent, "policyVersionId")).isEqualTo(TestRegistration.ID_OF_THE_POLICY);
        assertThat(field(consent, "givenAt")).isEqualTo(TestRegistration.NOW);
    }

    @Test
    void theStatisticsConsentIsSavedWhenItIsGiven() {
        Form form = validForm();
        form.statisticsConsent = true;

        service.register(form.toCommand(), NO_FAULTS_OF_THE_FORM);

        assertThat(registration.savedConsents)
                .extracting(Consent::getConsentKind)
                .containsExactly(ConsentKind.MAIN, ConsentKind.STATISTICS);
    }

    @Test
    void theSessionOfANewAccountBeginsWithTheMarkOfItsPassword() {
        String mark =
                service.register(validForm().toCommand(), NO_FAULTS_OF_THE_FORM).signInMark();

        assertThat(mark)
                .isEqualTo(SignInMark.of("hashed:" + TestRegistration.GOOD_PASSWORD, "anna.learner@example.com"));
    }

    @Test
    void whoRegistersAsATeacherTeachesAtOnce() {
        Form form = validForm();
        form.role = "teacher";

        SignedInUser signedIn =
                service.register(form.toCommand(), NO_FAULTS_OF_THE_FORM).user();

        assertThat(registration.savedUsers.get(0).isTeaches()).isTrue();
        assertThat(registration.savedUsers.get(0).isLearns()).isFalse();
        assertThat(registration.savedUsers.get(0).getRegistrationRole()).isEqualTo(RegistrationRole.TEACHER);
        assertThat(signedIn.roles()).containsExactly(Role.TEACHER);
    }

    @Test
    void aLearnerOf16IsStoredWithTheMonthOfComingOfAgeAndNotWithTheMonthOfBirth() {
        service.register(validForm().bornIn(2010, 5).toCommand(), NO_FAULTS_OF_THE_FORM);

        AppUser user = registration.savedUsers.get(0);
        assertThat(user.getAgeGroup()).isEqualTo(AgeGroup.FROM_14_TO_17);
        assertThat(user.getAdultFrom()).isEqualTo(LocalDate.of(2028, 6, 1));
    }

    @Test
    void aLearnerWhoTurns14ThisMonthIsAccepted() {
        service.register(validForm().bornIn(2012, 12).toCommand(), NO_FAULTS_OF_THE_FORM);

        assertThat(registration.savedUsers).hasSize(1);
    }

    @Test
    void aLearnerBornInJanuaryIsAccepted() {
        service.register(validForm().bornIn(2011, 1).toCommand(), NO_FAULTS_OF_THE_FORM);

        assertThat(registration.savedUsers.get(0).getAdultFrom()).isEqualTo(LocalDate.of(2029, 2, 1));
    }

    @Test
    void aPersonBelowTheAgeOfConsentIsRefused() {
        Form form = validForm();
        form.ageGroup = "below-consent-age";

        assertRefused(form, new Violation("ageGroup", "below-consent-age"));
    }

    @Test
    void aTeacherUnder18IsRefused() {
        Form form = validForm().bornIn(2010, 5);
        form.role = "teacher";

        assertRefused(form, new Violation("role", "teacher-under-18"));
    }

    @Test
    void aLearnerUnder18MustNameTheMonthAndTheYearOfBirthAndEachMissingOneIsNamedByItsOwnField() {
        Form withoutMonth = validForm().bornIn(2010, 5);
        withoutMonth.birthMonth = null;
        Form withoutYear = validForm().bornIn(2010, 5);
        withoutYear.birthYear = null;
        Form withoutBoth = validForm();
        withoutBoth.ageGroup = "14-17";

        assertRefused(withoutMonth, new Violation("birthMonth", "not-null"));
        assertRefused(withoutYear, new Violation("birthYear", "not-null"));
        assertRefused(withoutBoth, new Violation("birthYear", "not-null"), new Violation("birthMonth", "not-null"));
    }

    @Test
    void aMonthOfBirthThatDoesNotFitTheAgeGroupIsRefused() {
        // 18 since November 2026, an adult from 1 December 2026: not a person under 18 any more.
        assertRefused(validForm().bornIn(2008, 11), new Violation("birthMonth", "out-of-range"));
        // 14 only in January 2027: below the age of consent of the country.
        assertRefused(validForm().bornIn(2013, 1), new Violation("birthMonth", "out-of-range"));
    }

    @Test
    void aMonthThatCannotBeAMonthIsRefusedAtTheFieldOfTheMonthAndIsNotAnError() {
        assertRefused(validForm().bornIn(2010, 13), new Violation("birthMonth", "out-of-range"));
        assertRefused(validForm().bornIn(2010, 0), new Violation("birthMonth", "out-of-range"));
    }

    @Test
    void aYearThatCannotBeAYearOfBirthIsRefusedAtTheFieldOfTheYear() {
        assertRefused(validForm().bornIn(1899, 5), new Violation("birthYear", "out-of-range"));
        assertRefused(validForm().bornIn(2027, 5), new Violation("birthYear", "out-of-range"));
    }

    @Test
    void theYearAndTheMonthAreCheckedEachOnItsOwn() {
        Form bothImpossible = validForm().bornIn(1899, 13);
        Form withoutYearAndWithAnImpossibleMonth = validForm().bornIn(2010, 13);
        withoutYearAndWithAnImpossibleMonth.birthYear = null;

        assertRefused(
                bothImpossible,
                new Violation("birthYear", "out-of-range"),
                new Violation("birthMonth", "out-of-range"));
        assertRefused(
                withoutYearAndWithAnImpossibleMonth,
                new Violation("birthYear", "not-null"),
                new Violation("birthMonth", "out-of-range"));
    }

    @Test
    void theEarliestYearAndTheCurrentYearArePossibleAndOnlyDoNotFitTheAgeGroup() {
        // Born in 1900: an adult long ago. Born in 2026: below the age of consent. The pair is named, at the month.
        assertRefused(validForm().bornIn(1900, 5), new Violation("birthMonth", "out-of-range"));
        assertRefused(validForm().bornIn(2026, 5), new Violation("birthMonth", "out-of-range"));
    }

    @Test
    void anUnknownCountryLanguageOrTimeZoneIsRefused() {
        Form form = validForm();
        form.countryCode = "XX";
        form.interfaceLanguage = "xx";
        form.timeZone = "+02:00";

        assertRefused(
                form,
                new Violation("countryCode", "unknown"),
                new Violation("interfaceLanguage", "unknown"),
                new Violation("timeZone", "unknown"));
    }

    @Test
    void aRoleOrAnAgeGroupOutsideTheListsIsRefused() {
        Form form = validForm();
        form.role = "admin";
        form.ageGroup = "child";

        assertRefused(form, new Violation("role", "unknown"), new Violation("ageGroup", "unknown"));
    }

    @Test
    void aPolicyVersionThatIsNotTheCurrentOneIsRefused() {
        Form form = validForm();
        form.acceptedPolicyVersion = "0.9";

        assertRefused(form, new Violation("acceptedPolicyVersion", "outdated"));
    }

    @Test
    void aShortPasswordAndALeakedPasswordAreRefusedWithTheirReasons() {
        Form shortPassword = validForm();
        shortPassword.password = "quiet walk 123";
        Form leaked = validForm();
        leaked.password = "123456789987654321";

        assertRefused(shortPassword, new Violation("password", "size"));
        assertRefused(leaked, new Violation("password", "compromised"));
    }

    @Test
    void everyBrokenRuleIsNamedInOneAnswer() {
        Form form = validForm().bornIn(2010, 5);
        form.password = "short";
        form.role = "teacher";
        form.acceptedPolicyVersion = "0.9";

        assertRefused(
                form,
                new Violation("password", "size"),
                new Violation("acceptedPolicyVersion", "outdated"),
                new Violation("role", "teacher-under-18"));
    }

    @Test
    void theFaultsOfTheFormAndTheBrokenRulesAreNamedInOneAnswerTheFaultsOfTheFormFirst() {
        Form form = validForm();
        form.email = "not an address";
        form.password = "short";
        form.countryCode = "XX";
        Violation notAnAddress = new Violation("email", "email");

        assertRefused(
                form,
                List.of(notAnAddress),
                notAnAddress,
                new Violation("password", "size"),
                new Violation("countryCode", "unknown"));
    }

    @Test
    void aFaultOfTheFormAloneRefusesAFormThatBreaksNoRule() {
        Violation notAnAddress = new Violation("email", "email");

        assertRefused(validForm(), List.of(notAnAddress), notAnAddress);
    }

    @Test
    void aFieldNamedByTheCheckOfTheFormGetsNoSecondReasonWhetherItIsBlankOrMissing() {
        List<Violation> notFilledIn = Stream.of(
                        "password",
                        "countryCode",
                        "ageGroup",
                        "role",
                        "acceptedPolicyVersion",
                        "interfaceLanguage",
                        "timeZone")
                .map(field -> new Violation(field, "not-blank"))
                .toList();

        assertRefused(formWithEveryCheckedFieldAs(" "), notFilledIn, notFilledIn.toArray(Violation[]::new));
        assertRefused(formWithEveryCheckedFieldAs(null), notFilledIn, notFilledIn.toArray(Violation[]::new));
    }

    @Test
    void aPersonUnder18WithoutARoleIsStillAskedForTheYearAndTheMonthOfBirth() {
        Form form = validForm();
        form.ageGroup = "14-17";
        form.role = null;
        Violation withoutRole = new Violation("role", "not-blank");

        assertRefused(
                form,
                List.of(withoutRole),
                withoutRole,
                new Violation("birthYear", "not-null"),
                new Violation("birthMonth", "not-null"));
    }

    @Test
    void anAddressThatAlreadyHasAnAccountIsRefusedByItsNameWhateverTheCaseOfItsLetters() {
        registration.alreadyRegistered(OWNER, TestRegistration.ID_OF_RUSSIAN);
        Form form = validForm();
        form.email = " Anna.Learner@EXAMPLE.com ";

        assertRefusedAs(form, ErrorCode.EMAIL_TAKEN, null);

        assertThat(registration.savedUsers).isEmpty();
        assertThat(registration.savedConsents).isEmpty();
    }

    @Test
    void theOwnerOfTheTakenAddressGetsALetterInTheLanguageOfTheirScreen() {
        registration.alreadyRegistered(OWNER, TestRegistration.ID_OF_RUSSIAN);

        assertRefusedAs(validForm(), ErrorCode.EMAIL_TAKEN, null);

        assertThat(registration.letters.letters())
                .containsExactly(new Mail(
                        OWNER,
                        TestMailTexts.RUSSIAN_SUBJECT_OF_TAKEN_EMAIL,
                        TestMailTexts.RUSSIAN_TEXT_OF_TAKEN_EMAIL));
    }

    @Test
    void theFourthAttemptWithATakenAddressIsToldToWaitAndBringsNoFourthLetter() {
        registration.alreadyRegistered(OWNER, TestRegistration.ID_OF_RUSSIAN);
        assertRefusedAs(validForm(), ErrorCode.EMAIL_TAKEN, null);
        assertRefusedAs(validForm(), ErrorCode.EMAIL_TAKEN, null);
        assertRefusedAs(validForm(), ErrorCode.EMAIL_TAKEN, null);

        assertRefusedAs(validForm(), ErrorCode.TOO_MANY_ATTEMPTS, Duration.ofSeconds(60));

        assertThat(registration.letters.letters()).hasSize(3);
    }

    @Test
    void aFormThatBreaksARuleIsAnsweredWithTheRuleAndTheOwnerOfTheAddressGetsNoLetter() {
        registration.alreadyRegistered(OWNER, TestRegistration.ID_OF_RUSSIAN);
        Form form = validForm();
        form.password = "short";

        assertRefused(form, new Violation("password", "size"));

        assertThat(registration.letters.letters()).isEmpty();
        assertThat(registration.attempts.rows).isEmpty();
    }

    @Test
    void ofTwoFormsWithOneAddressSentAtOnceTheSecondIsAnsweredAsATakenAddress() {
        registration.anotherFormIsSavedFirst = true;

        assertRefusedAs(validForm(), ErrorCode.EMAIL_TAKEN, null);

        assertThat(registration.savedUsers).isEmpty();
        assertThat(registration.letters.letters()).extracting(Mail::to).containsExactly(OWNER);
    }

    @Test
    void aRefusalOfTheDatabaseThatIsNotAboutTheAddressStaysAnError() {
        registration.theDatabaseRefusesTheAccount = true;

        assertThatThrownBy(() -> service.register(validForm().toCommand(), NO_FAULTS_OF_THE_FORM))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(registration.letters.letters()).isEmpty();
    }

    private void assertRefusedAs(Form form, ErrorCode reason, Duration timeToWait) {
        assertThatThrownBy(() -> service.register(form.toCommand(), NO_FAULTS_OF_THE_FORM))
                .isInstanceOfSatisfying(RefusalException.class, refusal -> {
                    assertThat(refusal.getErrorCode()).isEqualTo(reason);
                    assertThat(refusal.getRetryAfter()).isEqualTo(timeToWait);
                });
    }

    private void assertRefused(Form form, Violation... expected) {
        assertRefused(form, NO_FAULTS_OF_THE_FORM, expected);
    }

    private void assertRefused(Form form, List<Violation> faultsOfTheForm, Violation... expected) {
        assertThatThrownBy(() -> service.register(form.toCommand(), faultsOfTheForm))
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal -> assertThat(refusal.getViolations()).containsExactly(expected));
        assertThat(registration.savedUsers).isEmpty();
        assertThat(registration.savedConsents).isEmpty();
    }

    // The fields the rules of registration look at; the e-mail address has no rule here.
    private static Form formWithEveryCheckedFieldAs(String value) {
        Form form = validForm();
        form.password = value;
        form.countryCode = value;
        form.ageGroup = value;
        form.role = value;
        form.acceptedPolicyVersion = value;
        form.interfaceLanguage = value;
        form.timeZone = value;
        return form;
    }

    private static Object field(Object owner, String name) {
        return ReflectionTestUtils.getField(owner, name);
    }
}
