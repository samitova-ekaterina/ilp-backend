package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.AntiForgery;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.mail.service.RecordingMailQueue;
import io.github.samitovaekaterina.ilp.reference.TestPolicyVersions;
import io.github.samitovaekaterina.ilp.users.TestLinks;
import io.github.samitovaekaterina.ilp.users.TestMailTexts;
import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class AccountSettingsIT extends IntegrationTestBase {

    private static final String EMAIL = "anna.lerner@account-settings.test";
    private static final String CORRECTED = "anna.learner@account-settings.test";
    private static final String BORIS = "boris@account-settings.test";
    private static final String PASSWORD = "a quiet walk before breakfast";
    private static final String NEW_PASSWORD = "a new phrase for the account";
    private static final String WRONG_PASSWORD = "not the password of the account";
    private static final String ME = "/api/v1/users/me";
    private static final String MY_PASSWORD = "/api/v1/users/me/password";
    private static final String MY_EMAIL = "/api/v1/users/me/email";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RecordingMailQueue queuedLetters;

    private Cookie session;

    private Cookie sessionOnAnotherDevice;

    @BeforeEach
    void aUserIsRegisteredAndSignedInOnTwoDevices() throws Exception {
        // Letters of other test classes may still lie here: the queue is one for the whole run.
        queuedLetters.forgetLetters();
        session = register(EMAIL);
        sessionOnAnotherDevice = signIn(EMAIL, PASSWORD)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
    }

    @AfterEach
    void removeWhatTheTestAdded() {
        queuedLetters.forgetLetters();
        asOwner().update("DELETE FROM core.failed_attempt");
        asOwner().update("DELETE FROM core.spring_session");
        asOwner().update("DELETE FROM core.app_user WHERE email LIKE '%@account-settings.test'");
    }

    @Test
    void withTheCurrentPasswordTheNewOneIsSetTheOtherDeviceSignsInAnewAndThisOneGoesOn() throws Exception {
        changePassword(session, PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(session)).andExpect(status().isOk());
        mockMvc.perform(get(ME).cookie(sessionOnAnotherDevice)).andExpect(status().isUnauthorized());
        signIn(EMAIL, PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.invalid-credentials"));
        signIn(EMAIL, NEW_PASSWORD).andExpect(status().isCreated());
    }

    @Test
    void afterTheChangeOfThePasswordTheOwnerGetsALetterAboutIt() throws Exception {
        changePassword(session, PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());

        // The first letter is the one with the link that confirms the address.
        List<Mail> letters = queuedLetters.letters();
        assertThat(letters).hasSize(2);
        assertThat(letters.get(1))
                .isEqualTo(new Mail(
                        EMAIL,
                        TestMailTexts.RUSSIAN_SUBJECT_OF_PASSWORD_CHANGED,
                        TestMailTexts.RUSSIAN_TEXT_OF_PASSWORD_CHANGED));
    }

    @Test
    void aWrongCurrentPasswordIsAnsweredAsAFaultOfItsFieldAndChangesNothing() throws Exception {
        changePassword(session, WRONG_PASSWORD, NEW_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("currentPassword"))
                .andExpect(jsonPath("$.errors[0].code").value("incorrect"));

        mockMvc.perform(get(ME).cookie(session)).andExpect(status().isOk());
        mockMvc.perform(get(ME).cookie(sessionOnAnotherDevice)).andExpect(status().isOk());
        signIn(EMAIL, PASSWORD).andExpect(status().isCreated());
        assertThat(queuedLetters.letters()).hasSize(1);
    }

    @Test
    void oneAnswerNamesTheWrongCurrentPasswordAndTheFaultOfTheNewOne() throws Exception {
        changePassword(session, WRONG_PASSWORD, "too short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[0].field").value("currentPassword"))
                .andExpect(jsonPath("$.errors[0].code").value("incorrect"))
                .andExpect(jsonPath("$.errors[1].field").value("password"))
                .andExpect(jsonPath("$.errors[1].code").value("size"));
    }

    @Test
    void aFormIsAnsweredOnceWithTheFaultsOfTheFormAndTheBrokenRulesTogether() throws Exception {
        changePassword(session, "", "too short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("currentPassword", "password")))
                .andExpect(jsonPath("$.errors[*].code", containsInAnyOrder("not-blank", "size")));
        correctEmail(session, WRONG_PASSWORD, "not an address")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("email", "currentPassword")))
                .andExpect(jsonPath("$.errors[*].code", containsInAnyOrder("email", "incorrect")));

        mockMvc.perform(get(ME).cookie(session)).andExpect(jsonPath("$.email").value(EMAIL));
        assertThat(queuedLetters.letters()).hasSize(1);
    }

    @Test
    void theFourthWrongCurrentPasswordInARowIsPausedAndThePauseIsKeptInTheDatabase() throws Exception {
        changePassword(session, WRONG_PASSWORD, NEW_PASSWORD).andExpect(status().isBadRequest());
        changePassword(session, WRONG_PASSWORD, NEW_PASSWORD).andExpect(status().isBadRequest());
        correctEmail(session, WRONG_PASSWORD, CORRECTED).andExpect(status().isBadRequest());

        // The count is one for both changes, and during the pause the right password is not accepted either.
        changePassword(session, PASSWORD, NEW_PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("auth.too-many-attempts"))
                .andExpect(header().exists("Retry-After"));
        String counted = asOwner().queryForObject("SELECT attempt_kind FROM core.failed_attempt", String.class);
        assertThat(counted).isEqualTo("password_check");
        signIn(EMAIL, PASSWORD).andExpect(status().isCreated());
    }

    @Test
    void bothChangesRequireSignIn() throws Exception {
        changePassword(null, PASSWORD, NEW_PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
        correctEmail(null, PASSWORD, CORRECTED)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));

        signIn(EMAIL, PASSWORD).andExpect(status().isCreated());
    }

    @Test
    void anAddressThatIsNotConfirmedIsCorrectedAndALetterGoesToTheNewOne() throws Exception {
        String sentToTheMistypedAddress =
                TestLinks.valueFrom(queuedLetters.letters().get(0));

        correctEmail(session, PASSWORD, "Anna.Learner@Account-Settings.Test").andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(CORRECTED))
                .andExpect(jsonPath("$.emailConfirmed").value(false));
        List<Mail> letters = queuedLetters.letters();
        assertThat(letters).hasSize(2);
        assertThat(letters.get(1).to()).isEqualTo(CORRECTED);
        confirm(sentToTheMistypedAddress)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("auth.link-used"));
        confirm(TestLinks.valueFrom(letters.get(1))).andExpect(status().isNoContent());
        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.email").value(CORRECTED))
                .andExpect(jsonPath("$.emailConfirmed").value(true));
    }

    @Test
    void afterTheCorrectionTheOtherDeviceSignsInAnewWithTheNewAddress() throws Exception {
        correctEmail(session, PASSWORD, CORRECTED).andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(session)).andExpect(status().isOk());
        mockMvc.perform(get(ME).cookie(sessionOnAnotherDevice)).andExpect(status().isUnauthorized());
        signIn(EMAIL, PASSWORD).andExpect(status().isUnauthorized());
        signIn(CORRECTED, PASSWORD).andExpect(status().isCreated());
    }

    @Test
    void aWrongCurrentPasswordCorrectsNoAddress() throws Exception {
        correctEmail(session, WRONG_PASSWORD, CORRECTED)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("currentPassword"))
                .andExpect(jsonPath("$.errors[0].code").value("incorrect"));

        mockMvc.perform(get(ME).cookie(session)).andExpect(jsonPath("$.email").value(EMAIL));
        assertThat(queuedLetters.letters()).hasSize(1);
    }

    @Test
    void aConfirmedAddressIsNotCorrected() throws Exception {
        confirm(TestLinks.valueFrom(queuedLetters.letters().get(0))).andExpect(status().isNoContent());

        correctEmail(session, PASSWORD, CORRECTED)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("user.email-already-confirmed"));

        mockMvc.perform(get(ME).cookie(session)).andExpect(jsonPath("$.email").value(EMAIL));
        mockMvc.perform(get(ME).cookie(sessionOnAnotherDevice)).andExpect(status().isOk());
    }

    @Test
    void theAddressOfAnotherAccountIsRefusedAndNothingChanges() throws Exception {
        register(BORIS);

        correctEmail(session, PASSWORD, "Boris@Account-Settings.Test")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("user.email-taken"));

        mockMvc.perform(get(ME).cookie(session)).andExpect(jsonPath("$.email").value(EMAIL));
        mockMvc.perform(get(ME).cookie(sessionOnAnotherDevice)).andExpect(status().isOk());
        // The two letters of the two registrations and no more.
        assertThat(queuedLetters.letters()).hasSize(2);
    }

    @Test
    void formsWithoutTheirFieldsAreAnsweredAsFieldsThatAreNotFilledIn() throws Exception {
        send(put(MY_PASSWORD), session, Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("currentPassword", "password")))
                .andExpect(jsonPath("$.errors[*].code", containsInAnyOrder("not-blank", "not-blank")));
        send(put(MY_EMAIL), session, Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("currentPassword", "email")))
                .andExpect(jsonPath("$.errors[*].code", containsInAnyOrder("not-blank", "not-blank")));
    }

    private Cookie register(String email) throws Exception {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("email", email);
        form.put("password", PASSWORD);
        form.put("countryCode", "LT");
        form.put("ageGroup", "adult");
        form.put("role", "learner");
        form.put("acceptedPolicyVersion", TestPolicyVersions.inForce(mockMvc));
        form.put("statisticsConsent", false);
        form.put("interfaceLanguage", "ru");
        form.put("timeZone", "Europe/Vilnius");
        return send(post("/api/v1/users"), null, form)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
    }

    private ResultActions signIn(String email, String password) throws Exception {
        return send(post("/api/v1/sessions"), null, Map.of("email", email, "password", password));
    }

    private ResultActions changePassword(Cookie cookie, String currentPassword, String password) throws Exception {
        return send(put(MY_PASSWORD), cookie, Map.of("currentPassword", currentPassword, "password", password));
    }

    private ResultActions correctEmail(Cookie cookie, String currentPassword, String email) throws Exception {
        return send(put(MY_EMAIL), cookie, Map.of("currentPassword", currentPassword, "email", email));
    }

    private ResultActions confirm(String value) throws Exception {
        return send(post("/api/v1/email-confirmations"), null, Map.of("value", value));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, Cookie cookie, Map<String, Object> body)
            throws Exception {
        if (cookie != null) {
            request.cookie(cookie);
        }
        return mockMvc.perform(request.with(AntiForgery.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(new ObjectMapper().writeValueAsString(body)));
    }
}
