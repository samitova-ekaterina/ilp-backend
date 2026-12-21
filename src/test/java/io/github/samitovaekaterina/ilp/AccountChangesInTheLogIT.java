package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.mail.service.RecordingMailQueue;
import io.github.samitovaekaterina.ilp.reference.TestPolicyVersions;
import io.github.samitovaekaterina.ilp.users.TestLinks;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@ExtendWith(OutputCaptureExtension.class)
class AccountChangesInTheLogIT extends IntegrationTestBase {

    private static final String MISTYPED = "anna.lerner@changes-in-the-log.test";

    private static final String EMAIL = "anna.learner@changes-in-the-log.test";

    private static final String PASSWORD = "a quiet walk before breakfast";

    private static final String NEW_PASSWORD = "a new phrase for the account";

    private static final String ONE_MORE_PASSWORD = "one more phrase after the letter";

    private static final String WRONG_PASSWORD = "a loud run after the supper";

    private static final String MY_PASSWORD = "/api/v1/users/me/password";

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RecordingMailQueue queuedLetters;

    private final List<String> valuesFromLetters = new ArrayList<>();

    private Cookie session;

    private Long idOfTheUser;

    @BeforeEach
    void aUserRegistersWithAMistypedAddress() throws Exception {
        // Letters of other test classes may still lie here: the queue is one for the whole run.
        queuedLetters.forgetLetters();
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("email", MISTYPED);
        form.put("password", PASSWORD);
        form.put("countryCode", "LT");
        form.put("ageGroup", "adult");
        form.put("role", "learner");
        form.put("acceptedPolicyVersion", TestPolicyVersions.inForce(mockMvc));
        form.put("statisticsConsent", false);
        form.put("interfaceLanguage", "en");
        form.put("timeZone", "Europe/Vilnius");
        session = send(post("/api/v1/users"), null, form)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
        idOfTheUser = asOwner().queryForObject("SELECT id FROM core.app_user WHERE email = ?", Long.class, MISTYPED);
    }

    @AfterEach
    void removeWhatTheTestAdded() {
        queuedLetters.forgetLetters();
        asOwner().update("DELETE FROM core.failed_attempt");
        asOwner().update("DELETE FROM core.spring_session");
        asOwner().update("DELETE FROM core.app_user WHERE email LIKE '%@changes-in-the-log.test'");
    }

    @Test
    void everyChangeOfAnAccountIsAnEventWithTheNumberOfTheUser(CapturedOutput output) throws Exception {
        makeEveryChange();

        assertThat(output).contains("email-correction: user " + idOfTheUser);
        assertThat(output).contains("email-confirmation: user " + idOfTheUser);
        assertThat(output).contains("password-change: user " + idOfTheUser);
        assertThat(output).contains("password-reset: user " + idOfTheUser);
        assertThat(output).contains("teaching-start: user " + idOfTheUser);
    }

    @Test
    void aWrongCurrentPasswordIsARefusalWithTheNumberOfTheUserAndSoIsOneNamedDuringAPause(CapturedOutput output)
            throws Exception {
        changePassword(WRONG_PASSWORD).andExpect(status().isBadRequest());
        changePassword(WRONG_PASSWORD).andExpect(status().isBadRequest());
        changePassword(WRONG_PASSWORD).andExpect(status().isBadRequest());

        changePassword(PASSWORD).andExpect(status().isTooManyRequests());

        assertThat(output).contains("password-check refused: auth.invalid-credentials, user " + idOfTheUser);
        assertThat(output).contains("password-check refused: auth.too-many-attempts, user " + idOfTheUser);
        assertThat(output).doesNotContain("password-change: user");
    }

    @Test
    void neitherAnAddressNorAPasswordNorAValueFromALetterGetsIntoTheLog(CapturedOutput output) throws Exception {
        changePassword(WRONG_PASSWORD).andExpect(status().isBadRequest());
        makeEveryChange();

        assertThat(valuesFromLetters).hasSize(2);
        assertThat(output)
                .doesNotContain("changes-in-the-log.test")
                .doesNotContain("anna.le")
                .doesNotContain(PASSWORD)
                .doesNotContain(NEW_PASSWORD)
                .doesNotContain(ONE_MORE_PASSWORD)
                .doesNotContain(WRONG_PASSWORD)
                .doesNotContain(valuesFromLetters.get(0))
                .doesNotContain(valuesFromLetters.get(1));
    }

    // The address is corrected and confirmed, the password is changed twice, "I teach" is switched on.
    private void makeEveryChange() throws Exception {
        send(put("/api/v1/users/me/email"), session, Map.of("currentPassword", PASSWORD, "email", EMAIL))
                .andExpect(status().isNoContent());
        send(post("/api/v1/email-confirmations"), null, Map.of("value", valueFromTheLastLetter()))
                .andExpect(status().isNoContent());
        send(put(MY_PASSWORD), session, Map.of("currentPassword", PASSWORD, "password", NEW_PASSWORD))
                .andExpect(status().isNoContent());
        send(post("/api/v1/password-reset-letters"), null, Map.of("email", EMAIL))
                .andExpect(status().isNoContent());
        send(
                        post("/api/v1/password-resets"),
                        null,
                        Map.of("value", valueFromTheLastLetter(), "password", ONE_MORE_PASSWORD))
                .andExpect(status().isNoContent());
        // The new password has closed every session, so "I teach" is switched on after a new sign-in.
        Cookie signedInAnew = send(
                        post("/api/v1/sessions"), null, Map.of("email", EMAIL, "password", ONE_MORE_PASSWORD))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
        send(put("/api/v1/users/me/teaching"), signedInAnew, null).andExpect(status().isNoContent());
    }

    private ResultActions changePassword(String currentPassword) throws Exception {
        return send(put(MY_PASSWORD), session, Map.of("currentPassword", currentPassword, "password", NEW_PASSWORD));
    }

    private String valueFromTheLastLetter() {
        List<Mail> letters = queuedLetters.letters();
        String value = TestLinks.valueFrom(letters.get(letters.size() - 1));
        valuesFromLetters.add(value);
        return value;
    }

    // A null body sends a request without one.
    private ResultActions send(MockHttpServletRequestBuilder request, Cookie cookie, Map<String, Object> body)
            throws Exception {
        if (cookie != null) {
            request.cookie(cookie);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body));
        }
        return mockMvc.perform(request.with(AntiForgery.token()));
    }
}
