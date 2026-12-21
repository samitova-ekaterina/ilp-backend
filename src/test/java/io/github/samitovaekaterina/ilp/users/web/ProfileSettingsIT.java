package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.AntiForgery;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.reference.TestPolicyVersions;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class ProfileSettingsIT extends IntegrationTestBase {

    private static final String EMAIL = "anna.learner@profile-settings.test";
    private static final String MINOR = "mia.learner@profile-settings.test";
    private static final String PASSWORD = "a quiet walk before breakfast";
    private static final String ME = "/api/v1/users/me";
    private static final String TEACHING = "/api/v1/users/me/teaching";

    @Autowired
    private MockMvc mockMvc;

    private Cookie session;

    private Cookie sessionOnAnotherDevice;

    @BeforeEach
    void anAdultLearnerIsRegisteredAndSignedInOnTwoDevices() throws Exception {
        session = register(EMAIL, false);
        sessionOnAnotherDevice = signIn(EMAIL);
    }

    @AfterEach
    void removeWhatTheTestAdded() {
        asOwner().update("DELETE FROM core.failed_attempt");
        asOwner().update("DELETE FROM core.spring_session");
        asOwner().update("DELETE FROM core.app_user WHERE email LIKE '%@profile-settings.test'");
    }

    @Test
    void theNameTheLanguageAndTheTimeZoneAreChangedAndSeenAtTheAddressOfMe() throws Exception {
        Map<String, Object> change = new LinkedHashMap<>();
        change.put("displayName", "  Anna  ");
        change.put("interfaceLanguage", "en");
        change.put("timeZone", "Europe/Warsaw");

        send(patch(ME), session, change).andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(sessionOnAnotherDevice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Anna"))
                .andExpect(jsonPath("$.interfaceLanguage").value("en"))
                .andExpect(jsonPath("$.timeZone").value("Europe/Warsaw"));
    }

    @Test
    void whatIsNotSentStaysAsItIs() throws Exception {
        send(patch(ME), session, Map.of("displayName", "Anna")).andExpect(status().isNoContent());
        send(patch(ME), session, Map.of()).andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.displayName").value("Anna"))
                .andExpect(jsonPath("$.interfaceLanguage").value("ru"))
                .andExpect(jsonPath("$.timeZone").value("Europe/Vilnius"));
    }

    @Test
    void oneAnswerNamesEveryFaultOfTheSettingsAndNothingIsChanged() throws Exception {
        Map<String, Object> change = new LinkedHashMap<>();
        change.put("displayName", "   ");
        change.put("interfaceLanguage", "xx");
        change.put("timeZone", "Mars/Olympus");

        send(patch(ME), session, change)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", contains("displayName", "interfaceLanguage", "timeZone")))
                .andExpect(jsonPath("$.errors[*].code", contains("not-blank", "unknown", "unknown")));

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.displayName").isEmpty())
                .andExpect(jsonPath("$.interfaceLanguage").value("ru"))
                .andExpect(jsonPath("$.timeZone").value("Europe/Vilnius"));
    }

    @Test
    void anAdultBeginsToTeachAndBothDevicesSeeTheRoleWithoutANewSignIn() throws Exception {
        mockMvc.perform(get(ME).cookie(sessionOnAnotherDevice)).andExpect(jsonPath("$.roles", contains("learner")));

        send(put(TEACHING), session, null).andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", contains("teacher", "learner")));
        mockMvc.perform(get(ME).cookie(sessionOnAnotherDevice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", contains("teacher", "learner")));
        Boolean teaches =
                asOwner().queryForObject("SELECT teaches FROM core.app_user WHERE email = ?", Boolean.class, EMAIL);
        assertThat(teaches).isTrue();
    }

    @Test
    void aSignInAfterTheSwitchBringsBothRolesAndASecondSwitchChangesNothing() throws Exception {
        send(put(TEACHING), session, null).andExpect(status().isNoContent());
        send(put(TEACHING), session, null).andExpect(status().isNoContent());

        Cookie signedInLater = signIn(EMAIL);

        mockMvc.perform(get(ME).cookie(signedInLater)).andExpect(jsonPath("$.roles", contains("teacher", "learner")));
    }

    @Test
    void aUserFromTheGroupOf14To17MayNotTeach() throws Exception {
        Cookie sessionOfTheMinor = register(MINOR, true);

        send(put(TEACHING), sessionOfTheMinor, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("auth.forbidden"));

        mockMvc.perform(get(ME).cookie(sessionOfTheMinor)).andExpect(jsonPath("$.roles", contains("learner")));
        Boolean teaches =
                asOwner().queryForObject("SELECT teaches FROM core.app_user WHERE email = ?", Boolean.class, MINOR);
        assertThat(teaches).isFalse();
    }

    @Test
    void theSettingsAndTheSwitchRequireSignIn() throws Exception {
        send(patch(ME), null, Map.of("displayName", "Anna"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
        send(put(TEACHING), null, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
    }

    private Cookie register(String email, boolean under18) throws Exception {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("email", email);
        form.put("password", PASSWORD);
        form.put("countryCode", "LT");
        form.put("ageGroup", under18 ? "14-17" : "adult");
        if (under18) {
            LocalDate sixteenYearsAgo = LocalDate.now(ZoneOffset.UTC).minusYears(16);
            form.put("birthYear", sixteenYearsAgo.getYear());
            form.put("birthMonth", sixteenYearsAgo.getMonthValue());
        }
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

    private Cookie signIn(String email) throws Exception {
        return send(post("/api/v1/sessions"), null, Map.of("email", email, "password", PASSWORD))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
    }

    // A null body sends a request without one.
    private ResultActions send(MockHttpServletRequestBuilder request, Cookie cookie, Map<String, Object> body)
            throws Exception {
        if (cookie != null) {
            request.cookie(cookie);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(new ObjectMapper().writeValueAsString(body));
        }
        return mockMvc.perform(request.with(AntiForgery.token()));
    }
}
