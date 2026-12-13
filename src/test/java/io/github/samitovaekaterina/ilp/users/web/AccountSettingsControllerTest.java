package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SessionMarks;
import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.TestRegistration.MarkingEncoder;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.service.SessionAccounts;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;

class AccountSettingsControllerTest {

    private static final String EMAIL = "anna@exampel.com";
    private static final String CORRECTED = "anna@example.com";
    private static final String CURRENT = TestRegistration.PASSWORD_OF_THE_OWNER;
    private static final String NEW_PASSWORD = "a new phrase for the account";

    private final TestClock clock = new TestClock(TestRegistration.NOW);

    private final TestRegistration registration = new TestRegistration();

    private final AccountSettingsController controller = new AccountSettingsController(
            registration.profiles(),
            registration.passwordChange(clock),
            registration.emailCorrection(clock),
            registration.teaching(),
            registration.learning(clock),
            registration.statisticsConsent(clock),
            new SessionSignIn(CookieCsrfTokenRepository.withHttpOnlyFalse()));

    private final AppUser anna = registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private String sessionOfTheRequest;

    // The mark of the sign-in data the account has at the start of a test: the session of the request keeps it.
    private String markAtTheStart;

    @BeforeEach
    void theRequestComesWithOneOfTwoSessionsOfThePerson() {
        registration.sessions.sessionOf(TestRegistration.ID_OF_THE_OWNER);
        sessionOfTheRequest = registration.sessions.sessionOf(TestRegistration.ID_OF_THE_OWNER);
        MockHttpSession session = new MockHttpSession(null, sessionOfTheRequest);
        markAtTheStart = new SessionAccounts(registration.accounts())
                .current(TestRegistration.ID_OF_THE_OWNER)
                .orElseThrow()
                .signInMark();
        SessionMarks.keep(session, markAtTheStart);
        request.setSession(session);
    }

    @AfterEach
    void forgetTheSignedInUser() {
        // The refresh also tells the current thread who is signed in; the next test must start without it.
        SecurityContextHolder.clearContext();
    }

    @Test
    void thePasswordOfThePersonOfTheSessionIsChangedAndOnlyTheSessionOfTheRequestGoesOn() {
        PasswordChangeRequest form = new PasswordChangeRequest(CURRENT, NEW_PASSWORD);

        controller.changePassword(form, checked(form), signedIn(), request, response);

        assertThat(anna.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + NEW_PASSWORD);
        assertThat(registration.sessions.open()).containsExactly(sessionOfTheRequest);
    }

    @Test
    void afterAChangeOfThePasswordTheSessionOfTheRequestKeepsTheMarkOfTheNewOne() {
        SessionAccounts marks = new SessionAccounts(registration.accounts());
        PasswordChangeRequest form = new PasswordChangeRequest(CURRENT, NEW_PASSWORD);

        controller.changePassword(form, checked(form), signedIn(), request, response);

        assertThat(request.getSession(false).getId()).isEqualTo(sessionOfTheRequest);
        assertThat(SessionMarks.keptBy(request.getSession(false)))
                .isEqualTo(marks.current(TestRegistration.ID_OF_THE_OWNER)
                        .orElseThrow()
                        .signInMark())
                .isNotEqualTo(markAtTheStart);
    }

    @Test
    void aRefusedChangeOfThePasswordLeavesTheMarkOfTheSessionAsItWas() {
        PasswordChangeRequest form = new PasswordChangeRequest("not the password of the owner", NEW_PASSWORD);

        assertThatThrownBy(() -> controller.changePassword(form, checked(form), signedIn(), request, response))
                .isInstanceOf(InvalidInputException.class);

        assertThat(SessionMarks.keptBy(request.getSession(false))).isEqualTo(markAtTheStart);
    }

    @Test
    void theAddressIsCorrectedAndTheSessionOfTheRequestRemembersTheNewOne() {
        EmailCorrectionRequest form = new EmailCorrectionRequest(CURRENT, CORRECTED);

        controller.correctEmail(form, checked(form), signedIn(), request, response);

        assertThat(anna.getEmail()).isEqualTo(CORRECTED);
        assertThat(registration.sessions.open()).containsExactly(sessionOfTheRequest);
        assertThat(request.getSession(false).getId()).isEqualTo(sessionOfTheRequest);
        SecurityContext remembered = (SecurityContext) request.getSession(false)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(remembered.getAuthentication().getPrincipal())
                .isEqualTo(new SignedInUser(TestRegistration.ID_OF_THE_OWNER, CORRECTED, Set.of(Role.LEARNER)));
        // The session goes on with the mark of the new address: a session let in by the earlier one does not.
        assertThat(SessionMarks.keptBy(request.getSession(false)))
                .isEqualTo(new SessionAccounts(registration.accounts())
                        .current(TestRegistration.ID_OF_THE_OWNER)
                        .orElseThrow()
                        .signInMark());
    }

    @Test
    void anAddressConfirmedBetweenTheSavingAndItsLetterLeavesTheSessionOfTheRequestWithTheNewMark() {
        // A letter asked for on another device is confirmed while this correction is being saved.
        registration.links.accountsById = id -> {
            anna.confirmEmail(TestRegistration.NOW);
            return Optional.of(anna);
        };
        EmailCorrectionRequest form = new EmailCorrectionRequest(CURRENT, CORRECTED);

        controller.correctEmail(form, checked(form), signedIn(), request, response);

        assertThat(anna.getEmail()).isEqualTo(CORRECTED);
        assertThat(anna.isEmailConfirmed()).isTrue();
        // What the check of sessions compares at the next request: the mark kept by the session and the account.
        assertThat(SessionMarks.keptBy(request.getSession(false)))
                .isEqualTo(new SessionAccounts(registration.accounts())
                        .current(TestRegistration.ID_OF_THE_OWNER)
                        .orElseThrow()
                        .signInMark())
                .isNotEqualTo(markAtTheStart);
    }

    @Test
    void aRefusedCorrectionLeavesTheAddressAndTheSessionAsTheyWere() {
        EmailCorrectionRequest form = new EmailCorrectionRequest("not the password of the owner", CORRECTED);

        assertThatThrownBy(() -> controller.correctEmail(form, checked(form), signedIn(), request, response))
                .isInstanceOf(InvalidInputException.class);

        assertThat(anna.getEmail()).isEqualTo(EMAIL);
        assertThat(request.getSession(false)
                        .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY))
                .isNull();
    }

    @Test
    void theNameTheLanguageAndTheTimeZoneOfThePersonOfTheSessionAreChanged() {
        controller.changeProfile(new ProfileChangeRequest("Anna", "en", "Europe/Warsaw"), signedIn(), request);

        assertThat(anna.getDisplayName()).isEqualTo("Anna");
        assertThat(anna.getInterfaceLanguageId()).isEqualTo(1L);
        assertThat(anna.getTimeZone()).isEqualTo("Europe/Warsaw");
    }

    @Test
    void aFieldTheFormLeavesOutStaysAsItIs() {
        controller.changeProfile(new ProfileChangeRequest("Anna", null, null), signedIn(), request);

        assertThat(anna.getDisplayName()).isEqualTo("Anna");
        assertThat(anna.getInterfaceLanguageId()).isEqualTo(TestRegistration.ID_OF_RUSSIAN);
        assertThat(anna.getTimeZone()).isEqualTo("Europe/Vilnius");
    }

    @Test
    void thePersonOfTheSessionBeginsToTeachAndTheSessionOfTheRequestGetsTheRoleAtOnce() {
        controller.startTeaching(signedIn(), request, response);

        assertThat(anna.isTeaches()).isTrue();
        assertThat(request.getSession(false).getId()).isEqualTo(sessionOfTheRequest);
        SecurityContext remembered = (SecurityContext) request.getSession(false)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(remembered.getAuthentication().getAuthorities())
                .extracting(Object::toString)
                .containsExactly("ROLE_TEACHER", "ROLE_LEARNER");
    }

    @Test
    void aTeacherBeginsToLearnAndTheSessionOfTheRequestGetsTheRoleAtOnce() {
        ReflectionTestUtils.setField(anna, "teaches", true);
        ReflectionTestUtils.setField(anna, "learns", false);

        controller.startLearning(signedIn(), request, response);

        assertThat(anna.isLearns()).isTrue();
        SecurityContext remembered = (SecurityContext) request.getSession(false)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(remembered.getAuthentication().getAuthorities())
                .extracting(Object::toString)
                .containsExactly("ROLE_TEACHER", "ROLE_LEARNER");
    }

    @Test
    void aPersonWhoLearnsAlreadyKeepsTheSessionOfTheRequestAsItWas() {
        controller.startLearning(signedIn(), request, response);

        assertThat(request.getSession(false)
                        .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY))
                .isNull();
    }

    @Test
    void theAnswerAboutStatisticsIsRecordedForThePersonOfTheSession() {
        controller.answerAboutStatistics(new StatisticsConsentRequest(true), signedIn(), request);
        assertThat(registration.accounts().hasStatisticsConsent(anna)).isTrue();

        controller.answerAboutStatistics(new StatisticsConsentRequest(false), signedIn(), request);
        assertThat(registration.accounts().hasStatisticsConsent(anna)).isFalse();
    }

    @Test
    void everyChangeFromASessionLetInByDataTheAccountNoLongerHasIsAnsweredAsNotSignedInAndChangesNothing() {
        ReflectionTestUtils.setField(anna, "learns", false);
        SessionMarks.keep(request.getSession(false), "the-mark-of-data-the-account-no-longer-has");
        PasswordChangeRequest password = new PasswordChangeRequest(CURRENT, NEW_PASSWORD);
        EmailCorrectionRequest address = new EmailCorrectionRequest(CURRENT, CORRECTED);

        assertNotSignedIn(
                () -> controller.changeProfile(new ProfileChangeRequest("Anna", null, null), signedIn(), request));
        assertNotSignedIn(() -> controller.changePassword(password, checked(password), signedIn(), request, response));
        assertNotSignedIn(() -> controller.correctEmail(address, checked(address), signedIn(), request, response));
        assertNotSignedIn(() -> controller.startTeaching(signedIn(), request, response));
        assertNotSignedIn(() -> controller.startLearning(signedIn(), request, response));
        assertNotSignedIn(
                () -> controller.answerAboutStatistics(new StatisticsConsentRequest(true), signedIn(), request));

        assertThat(anna.getDisplayName()).isNull();
        assertThat(anna.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + CURRENT);
        assertThat(anna.getEmail()).isEqualTo(EMAIL);
        assertThat(anna.isTeaches()).isFalse();
        assertThat(anna.isLearns()).isFalse();
        assertThat(registration.accounts().hasStatisticsConsent(anna)).isFalse();
        assertThat(registration.sessions.open()).hasSize(2);
    }

    @Test
    void whatTheCheckOfThePasswordFormFoundIsAnsweredInOneListWithTheBrokenRule() {
        PasswordChangeRequest form = new PasswordChangeRequest(null, "too short");
        BindingResult checkOfTheForm = checked(form);
        checkOfTheForm.addError(fault("currentPassword", "NotBlank"));

        assertThatThrownBy(() -> controller.changePassword(form, checkOfTheForm, signedIn(), request, response))
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal -> assertThat(refusal.getViolations())
                                .containsExactly(
                                        new Violation("currentPassword", "not-blank"),
                                        new Violation("password", "size")));

        assertThat(anna.getPasswordHash()).isEqualTo(MarkingEncoder.CURRENT + CURRENT);
    }

    @Test
    void whatTheCheckOfTheAddressFormFoundIsAnsweredInOneListWithTheWrongCurrentPassword() {
        EmailCorrectionRequest form = new EmailCorrectionRequest("not the password of the owner", "not an address");
        BindingResult checkOfTheForm = checked(form);
        checkOfTheForm.addError(fault("email", "Email"));

        assertThatThrownBy(() -> controller.correctEmail(form, checkOfTheForm, signedIn(), request, response))
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal -> assertThat(refusal.getViolations())
                                .containsExactly(
                                        new Violation("email", "email"),
                                        new Violation("currentPassword", "incorrect")));

        assertThat(anna.getEmail()).isEqualTo(EMAIL);
    }

    @Test
    void theFormsDoNotShowTheirValuesWhenTheyArePrinted() {
        assertThat(new PasswordChangeRequest(CURRENT, NEW_PASSWORD).toString()).isEqualTo("PasswordChangeRequest[...]");
        assertThat(new EmailCorrectionRequest(CURRENT, CORRECTED).toString()).isEqualTo("EmailCorrectionRequest[...]");
    }

    // What Spring hands to the controller for a form in which the check of the form has found nothing.
    private static BindingResult checked(Object form) {
        return new BeanPropertyBindingResult(form, "form");
    }

    // A fault written by hand in the shape the check of the form gives it.
    private static FieldError fault(String field, String rule) {
        String[] names = {rule + ".form." + field, rule};
        return new FieldError("form", field, null, false, names, null, null);
    }

    private static void assertNotSignedIn(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    }

    private static Authentication signedIn() {
        SignedInUser user = new SignedInUser(TestRegistration.ID_OF_THE_OWNER, EMAIL, Set.of(Role.LEARNER));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
