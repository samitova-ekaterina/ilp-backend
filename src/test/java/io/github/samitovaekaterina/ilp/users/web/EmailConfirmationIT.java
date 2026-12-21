package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

class EmailConfirmationIT extends IntegrationTestBase {

    private static final String EMAIL = "anna.learner@email-confirmation.test";
    private static final String ME = "/api/v1/users/me";
    private static final String CONFIRMATIONS = "/api/v1/email-confirmations";
    private static final String LETTERS = "/api/v1/email-confirmation-letters";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RecordingMailQueue queuedLetters;

    private Cookie session;

    @BeforeEach
    void aUserIsRegisteredAndSoSignedIn() throws Exception {
        // Letters of other test classes may still lie here: the queue is one for the whole run.
        queuedLetters.forgetLetters();
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("email", EMAIL);
        form.put("password", "a quiet walk before breakfast");
        form.put("countryCode", "LT");
        form.put("ageGroup", "adult");
        form.put("role", "learner");
        form.put("acceptedPolicyVersion", TestPolicyVersions.inForce(mockMvc));
        form.put("statisticsConsent", false);
        form.put("interfaceLanguage", "ru");
        form.put("timeZone", "Europe/Vilnius");
        session = mockMvc.perform(post("/api/v1/users")
                        .with(AntiForgery.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(new ObjectMapper().writeValueAsString(form)))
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
        asOwner().update("DELETE FROM core.app_user WHERE email LIKE '%@email-confirmation.test'");
    }

    @Test
    void afterRegistrationALetterWithALinkIsHandedOverAndOnlyTheHashOfItsValueIsStored() {
        Mail letter = theOnlyLetter();
        String value = TestLinks.valueFrom(letter);

        assertThat(letter)
                .isEqualTo(new Mail(
                        EMAIL,
                        TestMailTexts.RUSSIAN_SUBJECT_OF_EMAIL_CONFIRMATION,
                        TestMailTexts.russianTextOfEmailConfirmation("https://ilp.test/email-confirmation#" + value)));
        Map<String, Object> link = asOwner().queryForMap("""
                        SELECT l.purpose, l.token_hash, l.used_at IS NULL AS unused,
                               l.expires_at - l.created_at = interval '24 hours' AS works_for_a_day,
                               l.token_hash = encode(sha256(convert_to(?, 'UTF8')), 'hex') AS hash_of_the_value
                          FROM core.one_time_link l
                          JOIN core.app_user u ON u.id = l.app_user_id
                         WHERE u.email = ?
                        """, value, EMAIL);
        assertThat(link)
                .containsEntry("purpose", "email_confirmation")
                .containsEntry("unused", true)
                .containsEntry("works_for_a_day", true)
                .containsEntry("hash_of_the_value", true);
        assertThat((String) link.get("token_hash")).isNotEqualTo(value);
    }

    @Test
    void theValueFromTheLetterConfirmsTheAddressOnceAndWithoutSignIn() throws Exception {
        String value = TestLinks.valueFrom(theOnlyLetter());
        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.emailConfirmed").value(false));

        confirm(value).andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.emailConfirmed").value(true));
        confirm(value)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("auth.link-used"));
    }

    @Test
    void aValueThatStandsInNoLinkIsAnsweredAsAFaultOfItsField() throws Exception {
        confirm("not-a-value-from-a-letter")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("value"))
                .andExpect(jsonPath("$.errors[0].code").value("unknown"));

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.emailConfirmed").value(false));
    }

    @Test
    void aFormWithoutTheValueIsAnsweredAsAFieldThatIsNotFilledIn() throws Exception {
        mockMvc.perform(post(CONFIRMATIONS)
                        .with(AntiForgery.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("value"))
                .andExpect(jsonPath("$.errors[0].code").value("not-blank"));
    }

    @Test
    void aLinkWhoseTimeHasPassedConfirmsNothing() throws Exception {
        String value = TestLinks.valueFrom(theOnlyLetter());
        asOwner().update("""
                        UPDATE core.one_time_link
                           SET created_at = created_at - interval '25 hours', expires_at = expires_at - interval '25 hours'
                        """);

        confirm(value)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("auth.link-expired"));

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.emailConfirmed").value(false));
    }

    @Test
    void aLetterAskedForAgainBringsANewLinkAndClosesTheEarlierOne() throws Exception {
        askForTheLetterAgain().andExpect(status().isNoContent());

        List<Mail> letters = queuedLetters.letters();
        assertThat(letters).hasSize(2);
        confirm(TestLinks.valueFrom(letters.get(0)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("auth.link-used"));
        confirm(TestLinks.valueFrom(letters.get(1))).andExpect(status().isNoContent());
        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.emailConfirmed").value(true));
    }

    @Test
    void theFourthRequestForALetterInARowIsPausedAndThePauseIsKeptInTheDatabase() throws Exception {
        askForTheLetterAgain().andExpect(status().isNoContent());
        askForTheLetterAgain().andExpect(status().isNoContent());
        askForTheLetterAgain().andExpect(status().isNoContent());

        askForTheLetterAgain()
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("auth.too-many-attempts"))
                .andExpect(header().exists("Retry-After"));

        // The letter of the registration and three more: the refused request has brought none.
        assertThat(queuedLetters.letters()).hasSize(4);
        String counted = asOwner().queryForObject("SELECT attempt_kind FROM core.failed_attempt", String.class);
        assertThat(counted).isEqualTo("letter_request");
    }

    @Test
    void aUserWithAConfirmedAddressGetsNoLetterAgain() throws Exception {
        confirm(TestLinks.valueFrom(theOnlyLetter())).andExpect(status().isNoContent());

        askForTheLetterAgain()
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("user.email-already-confirmed"));

        assertThat(queuedLetters.letters()).hasSize(1);
    }

    @Test
    void askingForTheLetterAgainRequiresSignIn() throws Exception {
        mockMvc.perform(post(LETTERS).with(AntiForgery.token()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));

        assertThat(queuedLetters.letters()).hasSize(1);
    }

    private ResultActions confirm(String value) throws Exception {
        return mockMvc.perform(post(CONFIRMATIONS)
                .with(AntiForgery.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(new ObjectMapper().writeValueAsString(Map.of("value", value))));
    }

    private ResultActions askForTheLetterAgain() throws Exception {
        return mockMvc.perform(post(LETTERS).cookie(session).with(AntiForgery.token()));
    }

    private Mail theOnlyLetter() {
        List<Mail> letters = queuedLetters.letters();
        assertThat(letters).hasSize(1);
        return letters.get(0);
    }
}
