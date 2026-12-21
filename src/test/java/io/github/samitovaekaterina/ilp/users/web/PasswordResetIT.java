package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class PasswordResetIT extends IntegrationTestBase {

    private static final String EMAIL = "anna.learner@password-reset.test";
    private static final String NOBODY = "nobody@password-reset.test";
    private static final String OLD_PASSWORD = "a quiet walk before breakfast";
    private static final String NEW_PASSWORD = "a new phrase for the account";
    private static final String ME = "/api/v1/users/me";
    private static final String SESSIONS = "/api/v1/sessions";
    private static final String LETTERS = "/api/v1/password-reset-letters";
    private static final String RESETS = "/api/v1/password-resets";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RecordingMailQueue queuedLetters;

    private Cookie sessionOfTheRegistration;

    @BeforeEach
    void aUserIsRegisteredAndHasConfirmedTheAddress() throws Exception {
        // Letters of other test classes may still lie here: the queue is one for the whole run.
        queuedLetters.forgetLetters();
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("email", EMAIL);
        form.put("password", OLD_PASSWORD);
        form.put("countryCode", "LT");
        form.put("ageGroup", "adult");
        form.put("role", "learner");
        form.put("acceptedPolicyVersion", TestPolicyVersions.inForce(mockMvc));
        form.put("statisticsConsent", false);
        form.put("interfaceLanguage", "ru");
        form.put("timeZone", "Europe/Vilnius");
        sessionOfTheRegistration = send("/api/v1/users", form)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
        String valueOfTheConfirmation = TestLinks.valueFrom(theOnlyLetter());
        send("/api/v1/email-confirmations", Map.of("value", valueOfTheConfirmation))
                .andExpect(status().isNoContent());
        queuedLetters.forgetLetters();
    }

    @AfterEach
    void removeWhatTheTestAdded() {
        queuedLetters.forgetLetters();
        asOwner().update("DELETE FROM core.failed_attempt");
        asOwner().update("DELETE FROM core.spring_session");
        asOwner().update("DELETE FROM core.app_user WHERE email LIKE '%@password-reset.test'");
    }

    @Test
    void theAnswerIsTheSameForAnAddressWithAnAccountAndWithoutOneAndOnlyTheAccountGetsALetter() throws Exception {
        MockHttpServletResponse withAnAccount =
                askForTheLetter(EMAIL).andReturn().getResponse();
        MockHttpServletResponse withoutOne = askForTheLetter(NOBODY).andReturn().getResponse();

        assertThat(withAnAccount.getStatus()).isEqualTo(204).isEqualTo(withoutOne.getStatus());
        assertThat(withAnAccount.getContentAsString()).isEmpty();
        assertThat(withoutOne.getContentAsString()).isEmpty();
        assertThat(withAnAccount.getContentType()).isEqualTo(withoutOne.getContentType());
        assertThat(theOnlyLetter().to()).isEqualTo(EMAIL);
    }

    @Test
    void theLetterCarriesALinkThatWorksForAnHourAndOnlyTheHashOfItsValueIsStored() throws Exception {
        askForTheLetter(EMAIL).andExpect(status().isNoContent());

        Mail letter = theOnlyLetter();
        String value = TestLinks.valueFrom(letter);
        assertThat(letter)
                .isEqualTo(new Mail(
                        EMAIL,
                        TestMailTexts.RUSSIAN_SUBJECT_OF_PASSWORD_RESET,
                        TestMailTexts.russianTextOfPasswordReset("https://ilp.test/password-reset#" + value)));
        Map<String, Object> link = asOwner().queryForMap("""
                        SELECT l.token_hash, l.used_at IS NULL AS unused,
                               l.expires_at - l.created_at = interval '1 hour' AS works_for_an_hour,
                               l.token_hash = encode(sha256(convert_to(?, 'UTF8')), 'hex') AS hash_of_the_value
                          FROM core.one_time_link l
                          JOIN core.app_user u ON u.id = l.app_user_id
                         WHERE u.email = ? AND l.purpose = 'password_reset'
                        """, value, EMAIL);
        assertThat(link)
                .containsEntry("unused", true)
                .containsEntry("works_for_an_hour", true)
                .containsEntry("hash_of_the_value", true);
        assertThat((String) link.get("token_hash")).isNotEqualTo(value);
    }

    @Test
    void anAccountWhoseAddressIsNotConfirmedGetsTheSameAnswerAndNoLetter() throws Exception {
        asOwner().update("UPDATE core.app_user SET email_confirmed_at = NULL WHERE email = ?", EMAIL);

        askForTheLetter(EMAIL).andExpect(status().isNoContent());

        assertThat(queuedLetters.letters()).isEmpty();
    }

    @Test
    void theValueFromTheLetterSetsTheNewPasswordAndEveryDeviceHasToSignInAnew() throws Exception {
        Cookie sessionOnAnotherDevice = signIn(OLD_PASSWORD)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
        mockMvc.perform(get(ME).cookie(sessionOfTheRegistration)).andExpect(status().isOk());
        mockMvc.perform(get(ME).cookie(sessionOnAnotherDevice)).andExpect(status().isOk());
        askForTheLetter(EMAIL).andExpect(status().isNoContent());
        String value = TestLinks.valueFrom(theOnlyLetter());

        setNewPassword(value, NEW_PASSWORD).andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(sessionOfTheRegistration)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ME).cookie(sessionOnAnotherDevice)).andExpect(status().isUnauthorized());
        signIn(OLD_PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.invalid-credentials"));
        signIn(NEW_PASSWORD).andExpect(status().isCreated());
    }

    @Test
    void afterTheChangeTheOwnerGetsALetterAboutItWithoutALink() throws Exception {
        askForTheLetter(EMAIL).andExpect(status().isNoContent());
        String value = TestLinks.valueFrom(theOnlyLetter());

        setNewPassword(value, NEW_PASSWORD).andExpect(status().isNoContent());

        List<Mail> letters = queuedLetters.letters();
        assertThat(letters).hasSize(2);
        assertThat(letters.get(1))
                .isEqualTo(new Mail(
                        EMAIL,
                        TestMailTexts.RUSSIAN_SUBJECT_OF_PASSWORD_CHANGED,
                        TestMailTexts.RUSSIAN_TEXT_OF_PASSWORD_CHANGED));
        assertThat(letters.get(1).text()).doesNotContain("http");
    }

    @Test
    void theValueWorksOnce() throws Exception {
        askForTheLetter(EMAIL).andExpect(status().isNoContent());
        String value = TestLinks.valueFrom(theOnlyLetter());
        setNewPassword(value, NEW_PASSWORD).andExpect(status().isNoContent());

        setNewPassword(value, "one more phrase for the account")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("auth.link-used"));

        signIn(NEW_PASSWORD).andExpect(status().isCreated());
    }

    @Test
    void aLinkWhoseTimeHasPassedSetsNoPassword() throws Exception {
        askForTheLetter(EMAIL).andExpect(status().isNoContent());
        String value = TestLinks.valueFrom(theOnlyLetter());
        asOwner().update("""
                        UPDATE core.one_time_link
                           SET created_at = created_at - interval '2 hours', expires_at = expires_at - interval '2 hours'
                         WHERE purpose = 'password_reset'
                        """);

        setNewPassword(value, NEW_PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("auth.link-expired"));

        signIn(OLD_PASSWORD).andExpect(status().isCreated());
    }

    @Test
    void aPasswordThatBreaksTheRuleIsNamedAtItsFieldAndTheLinkStillWorks() throws Exception {
        askForTheLetter(EMAIL).andExpect(status().isNoContent());
        String value = TestLinks.valueFrom(theOnlyLetter());

        setNewPassword(value, "too short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("password"))
                .andExpect(jsonPath("$.errors[0].code").value("size"));

        setNewPassword(value, NEW_PASSWORD).andExpect(status().isNoContent());
        signIn(NEW_PASSWORD).andExpect(status().isCreated());
    }

    @Test
    void aValueThatStandsInNoLetterIsAnsweredAsAFaultOfItsField() throws Exception {
        setNewPassword("not-a-value-from-a-letter", NEW_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("value"))
                .andExpect(jsonPath("$.errors[0].code").value("unknown"));

        signIn(OLD_PASSWORD).andExpect(status().isCreated());
    }

    @Test
    void formsWithoutTheirFieldsAreAnsweredAsFieldsThatAreNotFilledIn() throws Exception {
        send(LETTERS, Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("email"))
                .andExpect(jsonPath("$.errors[0].code").value("not-blank"));
        send(RESETS, Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("value", "password")))
                .andExpect(jsonPath("$.errors[*].code", containsInAnyOrder("not-blank", "not-blank")));
        send(LETTERS, Map.of("email", "not an address"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("email"));

        assertThat(queuedLetters.letters()).isEmpty();
    }

    @Test
    void theFourthRequestForALetterInARowIsPausedAlsoForAnAddressWithoutAnAccount() throws Exception {
        for (String address : List.of(EMAIL, NOBODY)) {
            askForTheLetter(address).andExpect(status().isNoContent());
            askForTheLetter(address).andExpect(status().isNoContent());
            askForTheLetter(address).andExpect(status().isNoContent());

            askForTheLetter(address)
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.code").value("auth.too-many-attempts"))
                    .andExpect(header().exists("Retry-After"));
        }

        // Three letters for the account, none for the address without one and none for the refused requests.
        assertThat(queuedLetters.letters()).hasSize(3);
    }

    private ResultActions askForTheLetter(String email) throws Exception {
        return send(LETTERS, Map.of("email", email));
    }

    private ResultActions setNewPassword(String value, String password) throws Exception {
        return send(RESETS, Map.of("value", value, "password", password));
    }

    private ResultActions signIn(String password) throws Exception {
        return send(SESSIONS, Map.of("email", EMAIL, "password", password));
    }

    private ResultActions send(String address, Map<String, Object> body) throws Exception {
        return mockMvc.perform(post(address)
                .with(AntiForgery.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(new ObjectMapper().writeValueAsString(body)));
    }

    private Mail theOnlyLetter() {
        List<Mail> letters = queuedLetters.letters();
        assertThat(letters).hasSize(1);
        return letters.get(0);
    }
}
