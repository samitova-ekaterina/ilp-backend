package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.AntiForgery;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.security.RequestSession;
import io.github.samitovaekaterina.ilp.common.security.SessionMarks;
import io.github.samitovaekaterina.ilp.common.security.SessionStart;
import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.mail.service.RecordingMailQueue;
import io.github.samitovaekaterina.ilp.users.TestLinks;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import io.github.samitovaekaterina.ilp.users.service.Accounts;
import io.github.samitovaekaterina.ilp.users.service.EmailConfirmation;
import io.github.samitovaekaterina.ilp.users.service.PasswordChange;
import io.github.samitovaekaterina.ilp.users.service.SessionAccounts;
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
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * An operation that read an account, and a change of that account made before the operation is finished. Each test
 * does the two steps of the operation apart, with the change between them: the order two requests at once can fall
 * into, played without a race.
 */
class ChangesInTheMeantimeIT extends IntegrationTestBase {

    private static final String MISTYPED = "anna.lerner@changes-in-the-meantime.test";
    private static final String CORRECTED = "anna.learner@changes-in-the-meantime.test";
    private static final String PASSWORD = "a quiet walk before breakfast";
    private static final String ME = "/api/v1/users/me";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RecordingMailQueue queuedLetters;

    @Autowired
    private Accounts accounts;

    @Autowired
    private EmailConfirmation emailConfirmation;

    @Autowired
    private SignInService signInService;

    @Autowired
    private PasswordChange passwordChange;

    @Autowired
    private SessionAccounts sessionAccounts;

    @Autowired
    private SessionRepository<? extends Session> sessions;

    private Cookie sessionOfTheRegistration;

    @BeforeEach
    void anAdultLearnerIsRegisteredWithAMistypedAddress() throws Exception {
        // Letters of other test classes may still lie here: the queue is one for the whole run.
        queuedLetters.forgetLetters();
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("email", MISTYPED);
        form.put("password", PASSWORD);
        form.put("countryCode", "LT");
        form.put("ageGroup", "adult");
        form.put("role", "learner");
        form.put("acceptedPolicyVersion", "1.0");
        form.put("statisticsConsent", false);
        form.put("interfaceLanguage", "ru");
        form.put("timeZone", "Europe/Vilnius");
        sessionOfTheRegistration = send(post("/api/v1/users"), null, form)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
        queuedLetters.forgetLetters();
    }

    @AfterEach
    void removeWhatTheTestAdded() {
        queuedLetters.forgetLetters();
        asOwner().update("DELETE FROM core.failed_attempt");
        asOwner().update("DELETE FROM core.spring_session");
        asOwner().update("DELETE FROM core.app_user WHERE email LIKE '%@changes-in-the-meantime.test'");
    }

    @Test
    void aLetterForAnAccountReadBeforeItsAddressWasCorrectedGoesToTheCorrectedAddress() throws Exception {
        AppUser readBeforeTheCorrection = accounts.findByEmail(MISTYPED).orElseThrow();
        correctTheAddress();
        queuedLetters.forgetLetters();

        emailConfirmation.sendLetterTo(readBeforeTheCorrection);

        Mail letter = theOnlyLetter();
        assertThat(letter.to()).isEqualTo(CORRECTED);
        send(post("/api/v1/email-confirmations"), null, Map.of("value", TestLinks.valueFrom(letter)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(ME).cookie(sessionOfTheRegistration))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(CORRECTED))
                .andExpect(jsonPath("$.emailConfirmed").value(true));
    }

    @Test
    void aSessionBegunAfterTheCorrectionByASignInWithTheEarlierAddressIsNotLetIn() throws Exception {
        SessionStart checkedBeforeTheCorrection = signInService.signIn(MISTYPED, PASSWORD);
        correctTheAddress();
        // The correction has closed the other sessions there were; this one begins only now.
        Cookie begunAfterTheCorrection = SessionMarks.beginStored(sessions, checkedBeforeTheCorrection);

        mockMvc.perform(get(ME).cookie(begunAfterTheCorrection))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));

        // The session the address was corrected in goes on, request after request.
        mockMvc.perform(get(ME).cookie(sessionOfTheRegistration)).andExpect(status().isOk());
        mockMvc.perform(get(ME).cookie(sessionOfTheRegistration)).andExpect(status().isOk());
        assertThat(storedSessions()).isEqualTo(1);
    }

    @Test
    void aSessionBegunAfterTheSwitchITeachByASignInThatReadTheLearnerGetsTheRoleOfATeacher() throws Exception {
        SessionStart readBeforeTheSwitch = signInService.signIn(MISTYPED, PASSWORD);
        send(put("/api/v1/users/me/teaching"), sessionOfTheRegistration, null).andExpect(status().isNoContent());
        Cookie begunAfterTheSwitch = SessionMarks.beginStored(sessions, readBeforeTheSwitch);

        mockMvc.perform(get(ME).cookie(begunAfterTheSwitch))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", containsInAnyOrder("learner", "teacher")));
        // Kept in the session: the next request has the role as well.
        mockMvc.perform(get(ME).cookie(begunAfterTheSwitch))
                .andExpect(jsonPath("$.roles", containsInAnyOrder("learner", "teacher")));
        assertThat(storedSessions()).isEqualTo(2);
    }

    @Test
    void aPasswordChangeLetInBeforeTheAddressWasCorrectedOnAnotherDeviceChangesNoPassword() throws Exception {
        Long id = accounts.findByEmail(MISTYPED).orElseThrow().getId();
        // What a request of another device brought: its session was let in by the address before the correction.
        RequestSession letInBeforeTheCorrection = new RequestSession(
                "a-session-on-another-device",
                sessionAccounts.current(id).orElseThrow().signInMark());
        String hashBefore = passwordHashOf(id);
        correctTheAddress();
        queuedLetters.forgetLetters();

        assertThatThrownBy(() -> passwordChange.change(
                        id, PASSWORD, "a new phrase for the account", letInBeforeTheCorrection, List.of()))
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));

        assertThat(passwordHashOf(id)).isEqualTo(hashBefore);
        assertThat(queuedLetters.letters()).isEmpty();
        // The session the address was corrected in goes on with the password it knows.
        mockMvc.perform(get(ME).cookie(sessionOfTheRegistration)).andExpect(status().isOk());
    }

    @Test
    void aLetterForAnAccountReadBeforeItsAddressWasConfirmedIsRefusedAndGivesNoLink() throws Exception {
        AppUser readBeforeTheConfirmation = accounts.findByEmail(MISTYPED).orElseThrow();
        emailConfirmation.sendLetterTo(readBeforeTheConfirmation);
        send(post("/api/v1/email-confirmations"), null, Map.of("value", TestLinks.valueFrom(theOnlyLetter())))
                .andExpect(status().isNoContent());
        queuedLetters.forgetLetters();

        assertThatThrownBy(() -> emailConfirmation.sendLetterTo(readBeforeTheConfirmation))
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.EMAIL_ALREADY_CONFIRMED));

        assertThat(queuedLetters.letters()).isEmpty();
        assertThat(asOwner()
                        .queryForObject(
                                "SELECT count(*) FROM core.one_time_link WHERE app_user_id = ? AND used_at IS NULL",
                                Integer.class,
                                readBeforeTheConfirmation.getId()))
                .isZero();
    }

    private String passwordHashOf(Long id) {
        return asOwner().queryForObject("SELECT password_hash FROM core.app_user WHERE id = ?", String.class, id);
    }

    private void correctTheAddress() throws Exception {
        send(
                        put("/api/v1/users/me/email"),
                        sessionOfTheRegistration,
                        Map.of("currentPassword", PASSWORD, "email", CORRECTED))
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
        request.with(AntiForgery.token());
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(new ObjectMapper().writeValueAsString(body));
        }
        return mockMvc.perform(request);
    }

    private Mail theOnlyLetter() {
        List<Mail> letters = queuedLetters.letters();
        assertThat(letters).hasSize(1);
        return letters.get(0);
    }
}
