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

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.AntiForgery;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.mail.service.Mail;
import io.github.samitovaekaterina.ilp.mail.service.RecordingMailService;
import io.github.samitovaekaterina.ilp.reference.TestPolicyVersions;
import io.github.samitovaekaterina.ilp.users.TestMailTexts;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

class RegistrationIT extends IntegrationTestBase {

    private static final String EMAIL = "anna.learner@registration.test";

    // Closed and without a controller: a signed-in user gets 404 here, anyone else 401.
    private static final String CLOSED_ADDRESS = "/api/v1/nothing";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RecordingMailService sentLetters;

    private String versionInForce;

    @BeforeEach
    void readTheVersionInForce() throws Exception {
        versionInForce = TestPolicyVersions.inForce(mockMvc);
    }

    @AfterEach
    void removeWhatTheTestRegistered() {
        sentLetters.forgetLetters();
        asOwner().update("DELETE FROM core.failed_attempt");
        asOwner().update("DELETE FROM core.spring_session");
        asOwner().update("DELETE FROM core.app_user WHERE email LIKE '%@registration.test'");
    }

    @Test
    void aValidFormCreatesTheAccountWithTheEmailInLowerCaseAndTheHashedPassword() throws Exception {
        Map<String, Object> form = validForm();
        form.put("email", "Anna.Learner@Registration.Test");

        register(form).andExpect(status().isCreated()).andExpect(header().string("Location", "/api/v1/users/me"));

        Map<String, Object> user = asOwner().queryForMap("""
                        SELECT u.password_hash, u.age_group, u.registration_role, u.teaches, u.time_zone,
                               u.adult_from, c.code AS country, l.code AS language,
                               u.registered_at > now() - interval '1 minute' AS registered_just_now
                          FROM core.app_user u
                          JOIN core.country c ON c.id = u.country_id
                          JOIN core.language l ON l.id = u.interface_language_id
                         WHERE u.email = ?
                        """, EMAIL);
        assertThat((String) user.get("password_hash")).startsWith("$argon2id$").doesNotContain("quiet walk");
        assertThat(user)
                .containsEntry("age_group", "adult")
                .containsEntry("registration_role", "learner")
                .containsEntry("teaches", false)
                .containsEntry("time_zone", "Europe/Vilnius")
                .containsEntry("adult_from", null)
                .containsEntry("country", "LT")
                .containsEntry("language", "ru")
                .containsEntry("registered_just_now", true);
    }

    @Test
    void theMainConsentIsAlwaysSavedAndTheStatisticsConsentOnlyWhenGiven() throws Exception {
        Map<String, Object> withStatistics = validForm();
        withStatistics.put("email", "with.statistics@registration.test");
        withStatistics.put("statisticsConsent", true);

        register(validForm()).andExpect(status().isCreated());
        register(withStatistics).andExpect(status().isCreated());

        assertThat(consentsOf(EMAIL)).containsExactly("main " + versionInForce);
        assertThat(consentsOf("with.statistics@registration.test"))
                .containsExactly("main " + versionInForce, "statistics " + versionInForce);
    }

    @Test
    void theRegisteredUserIsAlreadySignedIn() throws Exception {
        MvcResult registered =
                register(validForm()).andExpect(status().isCreated()).andReturn();
        Cookie session = registered.getResponse().getCookie("SESSION");

        assertThat(session).isNotNull();
        mockMvc.perform(get(CLOSED_ADDRESS).cookie(session)).andExpect(status().isNotFound());
        mockMvc.perform(get(CLOSED_ADDRESS)).andExpect(status().isUnauthorized());
        // The session is filed under the number of the user, so all sessions of a user can be found later.
        String filedUnder = asOwner().queryForObject("SELECT principal_name FROM core.spring_session", String.class);
        Long idOfTheUser = asOwner().queryForObject("SELECT id FROM core.app_user WHERE email = ?", Long.class, EMAIL);
        assertThat(filedUnder).isEqualTo(String.valueOf(idOfTheUser));
    }

    @Test
    void aTeacherTeachesFromTheFirstDay() throws Exception {
        Map<String, Object> form = validForm();
        form.put("role", "teacher");

        register(form).andExpect(status().isCreated());

        Boolean teaches =
                asOwner().queryForObject("SELECT teaches FROM core.app_user WHERE email = ?", Boolean.class, EMAIL);
        assertThat(teaches).isTrue();
    }

    @Test
    void aLearnerOf16IsStoredWithTheMonthOfComingOfAge() throws Exception {
        LocalDate sixteenYearsAgo = LocalDate.now(ZoneOffset.UTC).minusYears(16);
        Map<String, Object> form = validForm();
        form.put("ageGroup", "14-17");
        form.put("birthYear", sixteenYearsAgo.getYear());
        form.put("birthMonth", sixteenYearsAgo.getMonthValue());

        register(form).andExpect(status().isCreated());

        Map<String, Object> user =
                asOwner().queryForMap("SELECT age_group, adult_from::text FROM core.app_user WHERE email = ?", EMAIL);
        LocalDate adultFrom = sixteenYearsAgo.plusYears(18).plusMonths(1).withDayOfMonth(1);
        assertThat(user).containsEntry("age_group", "14-17").containsEntry("adult_from", adultFrom.toString());
    }

    @Test
    void theVersionAcceptedBeforeTheCurrentOneIsRefusedAsOutdated() throws Exception {
        Map<String, Object> form = validForm();
        form.put("acceptedPolicyVersion", "1.0");

        register(form)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("acceptedPolicyVersion"))
                .andExpect(jsonPath("$.errors[0].code").value("outdated"));

        assertThat(registeredUsers()).isZero();
    }

    @Test
    void everyBrokenRuleIsNamedWithItsFieldAndNothingIsSaved() throws Exception {
        Map<String, Object> form = validForm();
        form.put("password", "quiet walk 123");
        form.put("countryCode", "XX");
        form.put("ageGroup", "below-consent-age");
        form.put("acceptedPolicyVersion", "0.9");

        register(form)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("common.bad-request"))
                .andExpect(jsonPath("$.errors.length()").value(4))
                .andExpect(jsonPath("$.errors[?(@.field == 'password')].code").value(hasItem("size")))
                .andExpect(
                        jsonPath("$.errors[?(@.field == 'countryCode')].code").value(hasItem("unknown")))
                .andExpect(jsonPath("$.errors[?(@.field == 'ageGroup')].code").value(hasItem("below-consent-age")))
                .andExpect(jsonPath("$.errors[?(@.field == 'acceptedPolicyVersion')].code")
                        .value(hasItem("outdated")));

        assertThat(registeredUsers()).isZero();
    }

    @Test
    void aTeacherUnder18AndALeakedPasswordAreRefused() throws Exception {
        LocalDate sixteenYearsAgo = LocalDate.now(ZoneOffset.UTC).minusYears(16);
        Map<String, Object> form = validForm();
        form.put("ageGroup", "14-17");
        form.put("birthYear", sixteenYearsAgo.getYear());
        form.put("birthMonth", sixteenYearsAgo.getMonthValue());
        form.put("role", "teacher");
        form.put("password", "123456789987654321");

        register(form)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[?(@.field == 'role')].code").value(hasItem("teacher-under-18")))
                .andExpect(jsonPath("$.errors[?(@.field == 'password')].code").value(hasItem("compromised")));

        assertThat(registeredUsers()).isZero();
    }

    @Test
    void anAddressThatAlreadyHasAnAccountIsRefusedAndTheOwnerGetsALetterInTheLanguageOfTheirScreen() throws Exception {
        register(validForm()).andExpect(status().isCreated());
        Map<String, Object> sameAddressInAnotherCase = validForm();
        sameAddressInAnotherCase.put("email", "ANNA.Learner@Registration.Test");

        register(sameAddressInAnotherCase)
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("user.email-taken"))
                .andExpect(cookie().doesNotExist("SESSION"));

        assertThat(registeredUsers()).isEqualTo(1);
        // The owner chose the Russian screen at registration, so the letter is in Russian.
        assertThat(sentLetters.letters())
                .containsExactly(new Mail(
                        EMAIL,
                        TestMailTexts.RUSSIAN_SUBJECT_OF_TAKEN_EMAIL,
                        TestMailTexts.RUSSIAN_TEXT_OF_TAKEN_EMAIL));
    }

    @Test
    void theAttemptWithATakenAddressIsCountedInTheDatabaseUnderAHashOfTheAddress() throws Exception {
        register(validForm()).andExpect(status().isCreated());

        register(validForm()).andExpect(status().isConflict());

        Map<String, Object> row = asOwner()
                .queryForMap("SELECT attempt_kind, subject_hash, failures, paused_until FROM core.failed_attempt");
        assertThat(row)
                .containsEntry("attempt_kind", "registration")
                .containsEntry("failures", 1)
                .containsEntry("paused_until", null);
        assertThat((String) row.get("subject_hash")).matches("[0-9a-f]{64}").doesNotContain("anna");
    }

    @Test
    void theFourthAttemptWithATakenAddressIsToldToWaitAndBringsNoFourthLetter() throws Exception {
        register(validForm()).andExpect(status().isCreated());
        register(validForm()).andExpect(status().isConflict());
        register(validForm()).andExpect(status().isConflict());
        register(validForm()).andExpect(status().isConflict());

        register(validForm())
                .andExpect(status().isTooManyRequests())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("auth.too-many-attempts"))
                // A minute at most, in whole seconds: 60 or a little less when the request took a moment.
                .andExpect(header().string("Retry-After", matchesPattern("60|[1-5]?[0-9]")));

        assertThat(sentLetters.letters()).hasSize(3);
        assertThat(registeredUsers()).isEqualTo(1);
    }

    @Test
    void anEmptyFormNamesEveryFieldThatMustBeFilledIn() throws Exception {
        register(new LinkedHashMap<>())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(9))
                .andExpect(jsonPath("$.errors[?(@.field == 'email')].code").value(hasItem("not-blank")))
                .andExpect(jsonPath("$.errors[?(@.field == 'password')].code").value(hasItem("not-blank")))
                .andExpect(jsonPath("$.errors[?(@.field == 'statisticsConsent')].code")
                        .value(hasItem("not-null")));
    }

    @Test
    void anAddressThatDoesNotLookLikeAnEmailIsRefused() throws Exception {
        Map<String, Object> form = validForm();
        form.put("email", "not an address");

        register(form)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'email')].code").value(hasItem("email")));
    }

    @Test
    void theFaultsOfTheFormAndTheBrokenRulesComeInOneAnswerAndNothingIsSaved() throws Exception {
        Map<String, Object> form = validForm();
        form.put("email", "not an address");
        form.put("password", "short");

        register(form)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("common.bad-request"))
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[?(@.field == 'email')].code").value(hasItem("email")))
                .andExpect(jsonPath("$.errors[?(@.field == 'password')].code").value(hasItem("size")));

        assertThat(registeredUsers()).isZero();
    }

    @Test
    void aBlankPasswordIsNamedOnlyAsNotFilledIn() throws Exception {
        Map<String, Object> form = validForm();
        form.put("password", "   ");

        register(form)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("password"))
                .andExpect(jsonPath("$.errors[0].code").value("not-blank"));
    }

    @Test
    void anAddressOfSpacesIsNamedOnlyAsNotFilledIn() throws Exception {
        Map<String, Object> form = validForm();
        form.put("email", "   ");

        register(form)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("email"))
                .andExpect(jsonPath("$.errors[0].code").value("not-blank"));
    }

    @Test
    void aFormSentWithoutTheAntiForgeryTokenIsRefusedBeforeAnyRuleIsChecked() throws Exception {
        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(validForm())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("auth.csrf"));

        assertThat(registeredUsers()).isZero();
    }

    private ResultActions register(Map<String, Object> form) throws Exception {
        return mockMvc.perform(post("/api/v1/users")
                .with(AntiForgery.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(form)));
    }

    // An adult learner from Lithuania with everything in order; a test changes what it checks.
    private Map<String, Object> validForm() {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("email", EMAIL);
        form.put("password", "a quiet walk before breakfast");
        form.put("countryCode", "LT");
        form.put("ageGroup", "adult");
        form.put("role", "learner");
        form.put("acceptedPolicyVersion", versionInForce);
        form.put("statisticsConsent", false);
        form.put("interfaceLanguage", "ru");
        form.put("timeZone", "Europe/Vilnius");
        return form;
    }

    private static String json(Map<String, Object> form) throws Exception {
        return new ObjectMapper().writeValueAsString(form);
    }

    private static List<String> consentsOf(String email) {
        return asOwner().queryForList("""
                        SELECT c.consent_kind || ' ' || p.version_number
                          FROM core.consent c
                          JOIN core.app_user u ON u.id = c.app_user_id
                          JOIN core.policy_version p ON p.id = c.policy_version_id
                         WHERE u.email = ?
                         ORDER BY c.consent_kind
                        """, String.class, email);
    }

    private static Integer registeredUsers() {
        return asOwner()
                .queryForObject(
                        "SELECT count(*) FROM core.app_user WHERE email LIKE '%@registration.test'", Integer.class);
    }
}
