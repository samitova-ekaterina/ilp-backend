package io.github.samitovaekaterina.ilp.users.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.AntiForgery;
import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.reference.TestPolicyVersions;
import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

class WhoAmIAndSignOutIT extends IntegrationTestBase {

    private static final String EMAIL = "anna.learner@who-am-i.test";

    private static final String ME = "/api/v1/users/me";

    private static final String CURRENT_SESSION = "/api/v1/sessions/current";

    @Autowired
    private MockMvc mockMvc;

    private Cookie session;

    @BeforeEach
    void aUserIsRegisteredAndSoSignedIn() throws Exception {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("email", EMAIL);
        form.put("password", "a quiet walk before breakfast");
        form.put("countryCode", "LT");
        form.put("ageGroup", "adult");
        form.put("role", "teacher");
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
        asOwner().update("DELETE FROM core.spring_session");
        asOwner().update("DELETE FROM core.app_user WHERE email LIKE '%@who-am-i.test'");
    }

    @Test
    void whoAmITellsTheDataOfTheSignedInUserAndNothingElse() throws Exception {
        mockMvc.perform(get(ME).cookie(session))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.displayName").value(nullValue()))
                .andExpect(jsonPath("$.roles.length()").value(1))
                .andExpect(jsonPath("$.roles[0]").value("teacher"))
                .andExpect(jsonPath("$.ageGroup").value("adult"))
                .andExpect(jsonPath("$.interfaceLanguage").value("ru"))
                .andExpect(jsonPath("$.timeZone").value("Europe/Vilnius"))
                .andExpect(jsonPath("$.emailConfirmed").value(false))
                .andExpect(jsonPath("$.statisticsConsentQuestionPending").value(false))
                .andExpect(jsonPath("$.statisticsConsent").value(false))
                // Nine fields and no more: neither the number of the row nor the hash of the password.
                .andExpect(jsonPath("$.length()").value(9))
                .andExpect(jsonPath("$.id").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void whoAmIShowsWhatHasChangedInTheAccountWithoutANewSignIn() throws Exception {
        asOwner()
                .update(
                        "UPDATE core.app_user SET display_name = 'Anna', email_confirmed_at = now() WHERE email = ?",
                        EMAIL);

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Anna"))
                .andExpect(jsonPath("$.emailConfirmed").value(true));
    }

    @Test
    void whoAmIIsClosedForAVisitorWhoIsNotSignedIn() throws Exception {
        mockMvc.perform(get(ME))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
    }

    @Test
    void aSignOutClosesTheSessionOnTheServerAndClearsItsCookie() throws Exception {
        mockMvc.perform(delete(CURRENT_SESSION).cookie(session).with(AntiForgery.token()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""))
                .andExpect(cookie().maxAge("SESSION", 0));

        assertThat(asOwner().queryForObject("SELECT count(*) FROM core.spring_session", Integer.class))
                .isZero();
    }

    @Test
    void afterASignOutTheOldSessionCookieOpensNothing() throws Exception {
        mockMvc.perform(get(ME).cookie(session)).andExpect(status().isOk());

        mockMvc.perform(delete(CURRENT_SESSION).cookie(session).with(AntiForgery.token()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void aSignOutOfAVisitorWhoIsNotSignedInIsRefused() throws Exception {
        mockMvc.perform(delete(CURRENT_SESSION).with(AntiForgery.token()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
    }

    @Test
    void aSignOutWithoutTheAntiForgeryTokenIsRefusedAndTheSessionGoesOn() throws Exception {
        mockMvc.perform(delete(CURRENT_SESSION).cookie(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("auth.csrf"));

        mockMvc.perform(get(ME).cookie(session)).andExpect(status().isOk());
    }

    @Test
    void aSignOutClosesOnlyTheSessionOfTheRequest() throws Exception {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("email", EMAIL);
        form.put("password", "a quiet walk before breakfast");
        Cookie sessionOnAnotherDevice = mockMvc.perform(post("/api/v1/sessions")
                        .with(AntiForgery.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(new ObjectMapper().writeValueAsString(form)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");

        mockMvc.perform(delete(CURRENT_SESSION).cookie(session).with(AntiForgery.token()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(sessionOnAnotherDevice)).andExpect(status().isOk());
    }
}
