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
import io.github.samitovaekaterina.ilp.TestLocks;
import io.github.samitovaekaterina.ilp.reference.TestPolicyVersions;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;

class WhoAmIAndSignOutIT extends IntegrationTestBase {

    private static final String EMAIL = "anna.learner@who-am-i.test";

    private static final String ME = "/api/v1/users/me";

    private static final String CURRENT_SESSION = "/api/v1/sessions/current";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PlatformTransactionManager transactionManager;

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
    void whoAmIIsReadFromOneSnapshotWhenANameARoleAndAnAnswerAboutStatisticsAreSavedBetweenItsReads() throws Exception {
        String before = answerOf(mockMvc.perform(get(ME).cookie(session)).andReturn());

        String during;
        try (TestLocks locks = new TestLocks(transactionManager);
                Connection connection = asOwner().getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            JdbcTemplate owner = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            // The owner locks the consents: the request stops where it reads them, with the account read already.
            owner.execute("LOCK TABLE core.consent IN ACCESS EXCLUSIVE MODE");
            Future<MvcResult> answer = locks.meanwhile(
                    () -> mockMvc.perform(get(ME).cookie(session)).andReturn());
            // The database shows the request waiting for the consents: the change is saved between its reads.
            locks.waitUntilWaiting(1);
            owner.update("UPDATE core.app_user SET display_name = 'Anna', learns = true WHERE email = ?", EMAIL);
            owner.update("""
                    INSERT INTO core.consent (app_user_id, consent_kind, given_at, policy_version_id)
                    SELECT c.app_user_id, 'statistics', c.given_at, c.policy_version_id
                      FROM core.consent c JOIN core.app_user u ON u.id = c.app_user_id
                     WHERE u.email = ? AND c.consent_kind = 'main'
                    """, EMAIL);
            connection.commit();
            during = answerOf(answer.get(TestLocks.AT_MOST.toSeconds(), TimeUnit.SECONDS));
        }

        assertThat(before).contains("\"displayName\":null", "\"roles\":[\"teacher\"]", "\"statisticsConsent\":false");
        assertThat(during).isEqualTo(before);
        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.displayName").value("Anna"))
                .andExpect(jsonPath("$.roles.length()").value(2))
                .andExpect(jsonPath("$.statisticsConsent").value(true));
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

    private static String answerOf(MvcResult result) throws Exception {
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
