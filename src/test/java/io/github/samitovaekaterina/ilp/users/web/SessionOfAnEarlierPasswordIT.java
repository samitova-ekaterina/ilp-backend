package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.AntiForgery;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.common.security.SessionMarks;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.mail.service.RecordingMailQueue;
import io.github.samitovaekaterina.ilp.reference.TestPolicyVersions;
import io.github.samitovaekaterina.ilp.users.TestLinks;
import io.github.samitovaekaterina.ilp.users.service.SignInService;
import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * A sign-in checks the password first and begins its session afterwards. Here the two steps are done apart, with a
 * change of the password between them: the order two requests at once can fall into, played without a race.
 */
class SessionOfAnEarlierPasswordIT extends IntegrationTestBase {

    private static final String EMAIL = "anna.learner@earlier-password.test";
    private static final String OLD_PASSWORD = "a quiet walk before breakfast";
    private static final String NEW_PASSWORD = "a new phrase for the account";
    private static final String ME = "/api/v1/users/me";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RecordingMailQueue queuedLetters;

    @Autowired
    private SignInService signInService;

    @Autowired
    private SessionRepository<? extends Session> sessions;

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
        sessionOfTheRegistration = send(post("/api/v1/users"), null, form)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
        send(post("/api/v1/email-confirmations"), null, Map.of("value", TestLinks.valueFrom(theOnlyLetter())))
                .andExpect(status().isNoContent());
        queuedLetters.forgetLetters();
    }

    @AfterEach
    void removeWhatTheTestAdded() {
        queuedLetters.forgetLetters();
        asOwner().update("DELETE FROM core.failed_attempt");
        asOwner().update("DELETE FROM core.spring_session");
        asOwner().update("DELETE FROM core.app_user WHERE email LIKE '%@earlier-password.test'");
    }

    @Test
    void aSessionBegunAfterThePasswordWasSetByALetterByASignInThatCheckedTheOldOneIsNotLetIn() throws Exception {
        SessionStart checkedBeforeTheChange = signInService.signIn(EMAIL, OLD_PASSWORD);
        setANewPasswordByALetter();
        // The change has closed every session there was; this one begins only now.
        Cookie begunAfterTheChange = SessionMarks.beginStored(sessions, checkedBeforeTheChange);

        mockMvc.perform(get(ME).cookie(begunAfterTheChange))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));

        assertThat(storedSessions()).isZero();
    }

    @Test
    void theSameSessionGoesOnWhenThePasswordWasNotReplaced() throws Exception {
        SessionStart checked = signInService.signIn(EMAIL, OLD_PASSWORD);
        Cookie begun = SessionMarks.beginStored(sessions, checked);

        mockMvc.perform(get(ME).cookie(begun)).andExpect(status().isOk());
        mockMvc.perform(get(ME).cookie(begun)).andExpect(status().isOk());

        // The session of the registration and this one.
        assertThat(storedSessions()).isEqualTo(2);
    }

    @Test
    void aSessionBegunAfterAChangeInTheSettingsByASignInThatCheckedTheOldPasswordIsNotLetIn() throws Exception {
        SessionStart checkedBeforeTheChange = signInService.signIn(EMAIL, OLD_PASSWORD);
        send(
                        put("/api/v1/users/me/password"),
                        sessionOfTheRegistration,
                        Map.of("currentPassword", OLD_PASSWORD, "password", NEW_PASSWORD))
                .andExpect(status().isNoContent());
        Cookie begunAfterTheChange = SessionMarks.beginStored(sessions, checkedBeforeTheChange);

        mockMvc.perform(get(ME).cookie(begunAfterTheChange)).andExpect(status().isUnauthorized());

        // The session the password was changed in goes on, request after request.
        mockMvc.perform(get(ME).cookie(sessionOfTheRegistration)).andExpect(status().isOk());
        mockMvc.perform(get(ME).cookie(sessionOfTheRegistration)).andExpect(status().isOk());
        assertThat(storedSessions()).isEqualTo(1);
    }

    @Test
    void aSessionWithoutAMarkOfThePasswordIsNotLetIn() throws Exception {
        SessionStart checked = signInService.signIn(EMAIL, OLD_PASSWORD);
        Cookie begunBeforeTheMarksAppeared = SessionMarks.beginStored(sessions, new SessionStart(checked.user(), null));

        mockMvc.perform(get(ME).cookie(begunBeforeTheMarksAppeared)).andExpect(status().isUnauthorized());
    }

    @Test
    void atAnOpenAddressASessionOfAnEarlierPasswordIsAnsweredAsAVisitorAndIsRemoved() throws Exception {
        SessionStart checkedBeforeTheChange = signInService.signIn(EMAIL, OLD_PASSWORD);
        setANewPasswordByALetter();
        Cookie begunAfterTheChange = SessionMarks.beginStored(sessions, checkedBeforeTheChange);

        mockMvc.perform(get("/api/v1/languages").cookie(begunAfterTheChange)).andExpect(status().isOk());

        assertThat(storedSessions()).isZero();
    }

    @Test
    void aSignInThatReplacesAHashMadeWithWeakerSettingsBeginsASessionThatGoesOn() throws Exception {
        String weaker = new Argon2PasswordEncoder(16, 32, 1, 4096, 1).encode(OLD_PASSWORD);
        asOwner().update("UPDATE core.app_user SET password_hash = ? WHERE email = ?", weaker, EMAIL);

        Cookie session = send(post("/api/v1/sessions"), null, Map.of("email", EMAIL, "password", OLD_PASSWORD))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");

        mockMvc.perform(get(ME).cookie(session)).andExpect(status().isOk());
        // The hash was replaced under the hand of the session of the registration: that session is over.
        mockMvc.perform(get(ME).cookie(sessionOfTheRegistration)).andExpect(status().isUnauthorized());
    }

    private void setANewPasswordByALetter() throws Exception {
        send(post("/api/v1/password-reset-letters"), null, Map.of("email", EMAIL))
                .andExpect(status().isNoContent());
        String value = TestLinks.valueFrom(theOnlyLetter());
        send(post("/api/v1/password-resets"), null, Map.of("value", value, "password", NEW_PASSWORD))
                .andExpect(status().isNoContent());
    }

    private Integer storedSessions() {
        return asOwner().queryForObject("SELECT count(*) FROM core.spring_session", Integer.class);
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

    private Mail theOnlyLetter() {
        List<Mail> letters = queuedLetters.letters();
        assertThat(letters).hasSize(1);
        return letters.get(0);
    }
}
