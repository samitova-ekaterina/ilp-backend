package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.samitovaekaterina.ilp.AntiForgery;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.reference.TestPolicyVersions;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

class SignInIT extends IntegrationTestBase {

    private static final String EMAIL = "anna.learner@sign-in.test";

    private static final String PASSWORD = "a quiet walk before breakfast";

    private static final String WRONG_PASSWORD = "a loud run after the supper";

    // Closed and without a controller: a signed-in user gets 404 here, anyone else 401.
    private static final String CLOSED_ADDRESS = "/api/v1/nothing";

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    private Cookie sessionOfTheRegistration;

    @BeforeEach
    void anAccountExists() throws Exception {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("email", EMAIL);
        form.put("password", PASSWORD);
        form.put("countryCode", "LT");
        form.put("ageGroup", "adult");
        form.put("role", "learner");
        form.put("acceptedPolicyVersion", TestPolicyVersions.inForce(mockMvc));
        form.put("statisticsConsent", false);
        form.put("interfaceLanguage", "en");
        form.put("timeZone", "Europe/Vilnius");
        sessionOfTheRegistration = mockMvc.perform(post("/api/v1/users")
                        .with(AntiForgery.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(form)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
    }

    @AfterEach
    void removeWhatTheTestAdded() {
        asOwner().update("DELETE FROM core.failed_attempt");
        asOwner().update("DELETE FROM core.spring_session");
        asOwner().update("DELETE FROM core.app_user WHERE email LIKE '%@sign-in.test'");
    }

    @Test
    void theRightAddressAndPasswordOpenASessionAndTheNextRequestKnowsTheUser() throws Exception {
        MvcResult signedIn = signIn(EMAIL, PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/sessions/current"))
                .andExpect(content().string(""))
                .andReturn();
        Cookie session = signedIn.getResponse().getCookie("SESSION");

        assertThat(session).isNotNull();
        mockMvc.perform(get(CLOSED_ADDRESS).cookie(session)).andExpect(status().isNotFound());
        mockMvc.perform(get(CLOSED_ADDRESS)).andExpect(status().isUnauthorized());
    }

    @Test
    void theAddressFitsInAnotherCaseOfItsLetters() throws Exception {
        signIn("Anna.Learner@SIGN-IN.test", PASSWORD).andExpect(status().isCreated());
    }

    @Test
    void theNumberOfTheSessionChangesAtSignInAndTheOldNumberStopsWorking() throws Exception {
        MvcResult signedIn = mockMvc.perform(post("/api/v1/sessions")
                        .cookie(sessionOfTheRegistration)
                        .with(AntiForgery.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(EMAIL, PASSWORD)))
                .andExpect(status().isCreated())
                .andReturn();
        Cookie session = signedIn.getResponse().getCookie("SESSION");

        assertThat(session).isNotNull();
        assertThat(session.getValue()).isNotEqualTo(sessionOfTheRegistration.getValue());
        mockMvc.perform(get(CLOSED_ADDRESS).cookie(session)).andExpect(status().isNotFound());
        mockMvc.perform(get(CLOSED_ADDRESS).cookie(sessionOfTheRegistration)).andExpect(status().isUnauthorized());
    }

    @Test
    void aSignInOverAnOlderSessionBeginsANewOneSoTheLifetimeIsCountedFromThisSignIn() throws Exception {
        asOwner()
                .update(
                        "UPDATE core.spring_session SET creation_time = creation_time - ?",
                        Duration.ofDays(10).toMillis());
        long beforeTheSignIn = System.currentTimeMillis();

        mockMvc.perform(post("/api/v1/sessions")
                        .cookie(sessionOfTheRegistration)
                        .with(AntiForgery.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(EMAIL, PASSWORD)))
                .andExpect(status().isCreated());

        // One row: the session of ten days ago is gone, and the one that stays was created at this sign-in.
        assertThat(asOwner().queryForList("SELECT creation_time FROM core.spring_session", Long.class))
                .hasSize(1)
                .allSatisfy(created -> assertThat(created).isGreaterThanOrEqualTo(beforeTheSignIn));
    }

    @Test
    void aWrongPasswordAndAnAddressWithoutAnAccountGetOneAndTheSameAnswer() throws Exception {
        MvcResult wrongPassword = signIn(EMAIL, WRONG_PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("auth.invalid-credentials"))
                .andExpect(cookie().doesNotExist("SESSION"))
                .andReturn();
        MvcResult noAccount = signIn("nobody@sign-in.test", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(cookie().doesNotExist("SESSION"))
                .andReturn();

        assertThat(withoutTheRequestNumber(noAccount)).isEqualTo(withoutTheRequestNumber(wrongPassword));
    }

    @Test
    void afterThreeWrongPasswordsTheNextAttemptIsToldToWaitEvenWithTheRightPassword() throws Exception {
        signIn(EMAIL, WRONG_PASSWORD).andExpect(status().isUnauthorized());
        signIn(EMAIL, WRONG_PASSWORD).andExpect(status().isUnauthorized());
        signIn(EMAIL, WRONG_PASSWORD).andExpect(status().isUnauthorized());

        signIn(EMAIL, PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("auth.too-many-attempts"))
                // A minute at most, in whole seconds: 60 or a little less when the request took a moment.
                .andExpect(header().string("Retry-After", matchesPattern("60|[1-5]?[0-9]")))
                .andExpect(cookie().doesNotExist("SESSION"));

        assertThat(asOwner()
                        .queryForObject(
                                "SELECT attempt_kind || ' ' || failures FROM core.failed_attempt", String.class))
                .isEqualTo("sign_in 3");
    }

    @Test
    void attemptsAreCountedForAnAddressWithoutAnAccountToo() throws Exception {
        signIn("nobody@sign-in.test", PASSWORD).andExpect(status().isUnauthorized());
        signIn("nobody@sign-in.test", PASSWORD).andExpect(status().isUnauthorized());
        signIn("nobody@sign-in.test", PASSWORD).andExpect(status().isUnauthorized());

        signIn("nobody@sign-in.test", PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("auth.too-many-attempts"));
    }

    @Test
    void aSuccessfulSignInRemovesTheCountOfFailures() throws Exception {
        signIn(EMAIL, WRONG_PASSWORD).andExpect(status().isUnauthorized());
        signIn(EMAIL, WRONG_PASSWORD).andExpect(status().isUnauthorized());

        signIn(EMAIL, PASSWORD).andExpect(status().isCreated());

        assertThat(asOwner().queryForObject("SELECT count(*) FROM core.failed_attempt", Integer.class))
                .isZero();
    }

    @Test
    void aHashMadeWithWeakerSettingsIsReplacedAtSignInAndThePasswordStillFits() throws Exception {
        String weaker = new Argon2PasswordEncoder(16, 32, 1, 4096, 1).encode(PASSWORD);
        asOwner().update("UPDATE core.app_user SET password_hash = ? WHERE email = ?", weaker, EMAIL);

        signIn(EMAIL, PASSWORD).andExpect(status().isCreated());

        assertThat(storedHash()).isNotEqualTo(weaker).startsWith("$argon2id$v=19$m=19456,t=2,p=1$");
        signIn(EMAIL, PASSWORD).andExpect(status().isCreated());
    }

    @Test
    void aHashMadeWithTheCurrentSettingsIsNotRewrittenAtSignIn() throws Exception {
        String before = storedHash();

        signIn(EMAIL, PASSWORD).andExpect(status().isCreated());

        assertThat(storedHash()).isEqualTo(before);
    }

    @Test
    void aUserWhoseDayOfComingOfAgeHasComeBecomesAnAdultAtSignInAndIsToBeAskedAboutStatisticsAnew() throws Exception {
        asOwner().update("""
                        INSERT INTO core.consent (app_user_id, consent_kind, given_at, policy_version_id)
                        SELECT u.id, 'statistics', u.registered_at, c.policy_version_id
                          FROM core.app_user u JOIN core.consent c ON c.app_user_id = u.id
                         WHERE u.email = ?
                        """, EMAIL);
        asOwner()
                .update(
                        "UPDATE core.app_user SET age_group = '14-17', adult_from = date '2020-01-01' WHERE email = ?",
                        EMAIL);

        Cookie session = signIn(EMAIL, PASSWORD)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");

        assertThat(asOwner()
                        .queryForObject(
                                "SELECT age_group || ' ' || (adult_from IS NULL) || ' '"
                                        + " || statistics_consent_question_pending FROM core.app_user WHERE email = ?",
                                String.class,
                                EMAIL))
                .isEqualTo("adult true true");
        // The consent given before 18 stays as history with the moment it was withdrawn; the main one is in force.
        assertThat(asOwner().queryForList("""
                        SELECT c.consent_kind || ' ' || (c.withdrawn_at IS NOT NULL)
                          FROM core.consent c JOIN core.app_user u ON u.id = c.app_user_id
                         WHERE u.email = ? ORDER BY 1
                        """, String.class, EMAIL)).containsExactly("main false", "statistics true");
        mockMvc.perform(get("/api/v1/users/me").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ageGroup").value("adult"))
                .andExpect(jsonPath("$.statisticsConsentQuestionPending").value(true));
    }

    @Test
    void aUserWhoseDayOfComingOfAgeIsStillAheadStaysInTheGroupUnder18() throws Exception {
        asOwner()
                .update(
                        "UPDATE core.app_user SET age_group = '14-17', adult_from = date '2999-01-01' WHERE email = ?",
                        EMAIL);

        Cookie session = signIn(EMAIL, PASSWORD)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");

        assertThat(asOwner()
                        .queryForObject(
                                "SELECT age_group || ' ' || adult_from || ' ' || statistics_consent_question_pending"
                                        + " FROM core.app_user WHERE email = ?",
                                String.class,
                                EMAIL))
                .isEqualTo("14-17 2999-01-01 false");
        mockMvc.perform(get("/api/v1/users/me").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ageGroup").value("14-17"));
    }

    @Test
    void anEmptyFormNamesBothFieldsAndIsNotCountedAsAnAttempt() throws Exception {
        mockMvc.perform(post("/api/v1/sessions")
                        .with(AntiForgery.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[?(@.field == 'email')].code").value(hasItem("not-blank")))
                .andExpect(jsonPath("$.errors[?(@.field == 'password')].code").value(hasItem("not-blank")));

        assertThat(asOwner().queryForObject("SELECT count(*) FROM core.failed_attempt", Integer.class))
                .isZero();
    }

    @Test
    void aSignInSentWithoutTheAntiForgeryTokenIsRefusedBeforeThePasswordIsChecked() throws Exception {
        mockMvc.perform(post("/api/v1/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(EMAIL, WRONG_PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("auth.csrf"));

        assertThat(asOwner().queryForObject("SELECT count(*) FROM core.failed_attempt", Integer.class))
                .isZero();
    }

    private ResultActions signIn(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/sessions")
                .with(AntiForgery.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(email, password)));
    }

    private static String json(String email, String password) throws Exception {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("email", email);
        form.put("password", password);
        return JSON.writeValueAsString(form);
    }

    // The number of the request is the only part of the answer that may differ between two refusals.
    private static JsonNode withoutTheRequestNumber(MvcResult answer) throws Exception {
        JsonNode body = JSON.readTree(answer.getResponse().getContentAsString());
        ((ObjectNode) body).remove("requestId");
        return body;
    }

    private static String storedHash() {
        return asOwner().queryForObject("SELECT password_hash FROM core.app_user WHERE email = ?", String.class, EMAIL);
    }
}
