package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SessionMarks;
import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.service.SessionAccounts;
import java.net.URI;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;

class UserControllerTest {

    private final TestRegistration registration = new TestRegistration();

    private final UserController controller = new UserController(
            registration.service(),
            registration.profiles(),
            new SessionSignIn(CookieCsrfTokenRepository.withHttpOnlyFalse()));

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach
    void forgetTheSignedInUser() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void aRegisteredUserGetsTheAddressOfMeAndIsAlreadySignedIn() {
        RegistrationRequest form = form("a quiet walk before breakfast");

        ResponseEntity<Void> answer = controller.register(form, checked(form), request, response);

        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(answer.getHeaders().getLocation()).isEqualTo(URI.create("/api/v1/users/me"));
        assertThat(answer.hasBody()).isFalse();
        SecurityContext remembered = (SecurityContext) request.getSession(false)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(remembered.getAuthentication().getName())
                .isEqualTo(String.valueOf(TestRegistration.ID_OF_THE_NEW_USER));
    }

    @Test
    void theSessionOfARegisteredUserKeepsTheMarkOfThePasswordOfTheNewAccount() {
        RegistrationRequest form = form("a quiet walk before breakfast");

        controller.register(form, checked(form), request, response);

        assertThat(SessionMarks.keptBy(request.getSession(false)))
                .isEqualTo(new SessionAccounts(registration.accounts())
                        .current(TestRegistration.ID_OF_THE_NEW_USER)
                        .orElseThrow()
                        .signInMark());
    }

    @Test
    void aRefusedRegistrationSignsNobodyIn() {
        RegistrationRequest form = form("short");

        assertThatThrownBy(() -> controller.register(form, checked(form), request, response))
                .isInstanceOf(InvalidInputException.class);

        assertThat(request.getSession(false)).isNull();
    }

    @Test
    void whatTheCheckOfTheFormFoundIsAnsweredInOneListWithTheBrokenRules() {
        RegistrationRequest form = form("short");
        BindingResult checkOfTheForm = checked(form);
        checkOfTheForm.addError(fault("timeZone", "NotBlank"));

        assertThatThrownBy(() -> controller.register(form, checkOfTheForm, request, response))
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal -> assertThat(refusal.getViolations())
                                .containsExactly(
                                        new Violation("timeZone", "not-blank"), new Violation("password", "size")));

        assertThat(request.getSession(false)).isNull();
    }

    @Test
    void aFormWithoutTheAnswerAboutStatisticsIsHandedOverAndRefusedByItsFault() {
        RegistrationRequest form = new RegistrationRequest(
                "anna.learner@example.com",
                "a quiet walk before breakfast",
                "LT",
                "adult",
                null,
                null,
                "learner",
                "1.0",
                null,
                "ru",
                "Europe/Vilnius");
        BindingResult checkOfTheForm = checked(form);
        checkOfTheForm.addError(fault("statisticsConsent", "NotNull"));

        assertThatThrownBy(() -> controller.register(form, checkOfTheForm, request, response))
                .isInstanceOfSatisfying(
                        InvalidInputException.class,
                        refusal -> assertThat(refusal.getViolations())
                                .containsExactly(new Violation("statisticsConsent", "not-null")));
    }

    @Test
    void theAnswerAboutStatisticsReachesTheServiceAsItWasGiven() {
        RegistrationRequest withConsent = new RegistrationRequest(
                "anna.learner@example.com",
                "a quiet walk before breakfast",
                "LT",
                "adult",
                null,
                null,
                "learner",
                "1.0",
                true,
                "ru",
                "Europe/Vilnius");

        assertThat(withConsent.toCommand().statisticsConsent()).isTrue();
        assertThat(form("a quiet walk before breakfast").toCommand().statisticsConsent())
                .isFalse();
    }

    @Test
    void theTextOfTheFormForTheLogHasNeitherThePasswordNorTheEmail() {
        assertThat(form("a quiet walk before breakfast").toString())
                .isNotBlank()
                .doesNotContain("quiet walk")
                .doesNotContain("anna");
    }

    @Test
    void whoAmITellsTheRolesOfTheAccountAndNotTheOnesOfTheSession() {
        registration
                .alreadyRegistered("anna.learner@example.com", TestRegistration.ID_OF_RUSSIAN)
                .startTeaching();
        SignedInUser signedIn =
                new SignedInUser(TestRegistration.ID_OF_THE_OWNER, "anna.learner@example.com", Set.of(Role.LEARNER));

        MeResponse me = controller.findMe(
                UsernamePasswordAuthenticationToken.authenticated(signedIn, null, signedIn.authorities()));

        // The account teaches and learns, the session has not caught up yet; the roles go in the order of their list.
        assertThat(me)
                .isEqualTo(new MeResponse(
                        "anna.learner@example.com",
                        null,
                        List.of("teacher", "learner"),
                        "adult",
                        "ru",
                        "Europe/Vilnius",
                        false,
                        false,
                        false));
    }

    // What Spring hands to the controller for a form in which the check of the form has found nothing.
    private static BindingResult checked(RegistrationRequest form) {
        return new BeanPropertyBindingResult(form, "registrationRequest");
    }

    // A fault written by hand in the shape the check of the form gives it.
    private static FieldError fault(String field, String rule) {
        String[] names = {rule + ".registrationRequest." + field, rule};
        return new FieldError("registrationRequest", field, null, false, names, null, null);
    }

    private static RegistrationRequest form(String password) {
        return new RegistrationRequest(
                "anna.learner@example.com",
                password,
                "LT",
                "adult",
                null,
                null,
                "learner",
                "1.0",
                false,
                "ru",
                "Europe/Vilnius");
    }
}
