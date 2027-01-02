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
import io.github.samitovaekaterina.ilp.reference.TestPolicyVersions;
import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class StatisticsConsentIT extends IntegrationTestBase {

    private static final String EMAIL = "anna.learner@statistics-consent.test";
    private static final String ME = "/api/v1/users/me";
    private static final String CONSENT = "/api/v1/users/me/statistics-consent";
    private static final String ROWS = """
            SELECT c.withdrawn_at IS NULL AS in_force, p.version_number
              FROM core.consent c
              JOIN core.app_user u ON u.id = c.app_user_id
              JOIN core.policy_version p ON p.id = c.policy_version_id
             WHERE u.email = ? AND c.consent_kind = 'statistics'
             ORDER BY c.id
            """;

    @Autowired
    private MockMvc mockMvc;

    private Cookie session;

    @BeforeEach
    void aUserIsRegisteredWithoutTheStatisticsConsent() throws Exception {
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
        asOwner().update("DELETE FROM core.spring_session");
        asOwner().update("DELETE FROM core.app_user WHERE email LIKE '%@statistics-consent.test'");
    }

    @Test
    void theAnswerYesGivesTheConsentToTheCurrentPolicyVersionAndTheAddressOfMeShowsIt() throws Exception {
        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.statisticsConsent").value(false));

        answer(session, "{\"given\": true}").andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.statisticsConsent").value(true));
        List<Map<String, Object>> rows = asOwner().queryForList(ROWS, EMAIL);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0))
                .containsEntry("in_force", true)
                .containsEntry("version_number", TestPolicyVersions.inForce(mockMvc));
    }

    @Test
    void aSecondYesAddsNoSecondConsent() throws Exception {
        answer(session, "{\"given\": true}").andExpect(status().isNoContent());
        answer(session, "{\"given\": true}").andExpect(status().isNoContent());

        assertThat(asOwner().queryForList(ROWS, EMAIL)).hasSize(1);
    }

    @Test
    void theAnswerNoWithdrawsTheConsentAndItsRowStaysAsHistory() throws Exception {
        answer(session, "{\"given\": true}").andExpect(status().isNoContent());

        answer(session, "{\"given\": false}").andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.statisticsConsent").value(false));
        List<Map<String, Object>> rows = asOwner().queryForList(ROWS, EMAIL);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("in_force", false);
    }

    @Test
    void aConsentGivenAgainAfterAWithdrawalIsANewRow() throws Exception {
        answer(session, "{\"given\": true}").andExpect(status().isNoContent());
        answer(session, "{\"given\": false}").andExpect(status().isNoContent());

        answer(session, "{\"given\": true}").andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.statisticsConsent").value(true));
        List<Map<String, Object>> rows = asOwner().queryForList(ROWS, EMAIL);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).containsEntry("in_force", false);
        assertThat(rows.get(1)).containsEntry("in_force", true);
    }

    @Test
    void eitherAnswerClosesTheQuestionAskedAnewAfterComingOfAge() throws Exception {
        theQuestionWaitsForAnAnswer();
        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.statisticsConsentQuestionPending").value(true));

        answer(session, "{\"given\": false}").andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.statisticsConsentQuestionPending").value(false))
                .andExpect(jsonPath("$.statisticsConsent").value(false));
        assertThat(asOwner().queryForList(ROWS, EMAIL)).isEmpty();

        theQuestionWaitsForAnAnswer();
        answer(session, "{\"given\": true}").andExpect(status().isNoContent());

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.statisticsConsentQuestionPending").value(false))
                .andExpect(jsonPath("$.statisticsConsent").value(true));
    }

    // Jackson by itself reads 2 as true, and a consent nobody gave would be kept.
    @ParameterizedTest
    @ValueSource(strings = {"2", "0", "\"true\""})
    void anAnswerOfAnotherKindGivesNoConsent(String given) throws Exception {
        theQuestionWaitsForAnAnswer();

        answer(session, "{\"given\": " + given + "}").andExpect(status().isBadRequest());

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.statisticsConsentQuestionPending").value(true));
        assertThat(asOwner().queryForList(ROWS, EMAIL)).isEmpty();
    }

    @Test
    void aFormWithoutTheAnswerChangesNothing() throws Exception {
        theQuestionWaitsForAnAnswer();

        answer(session, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("given"))
                .andExpect(jsonPath("$.errors[0].code").value("not-null"));

        mockMvc.perform(get(ME).cookie(session))
                .andExpect(jsonPath("$.statisticsConsentQuestionPending").value(true))
                .andExpect(jsonPath("$.statisticsConsent").value(false));
    }

    @Test
    void theAnswerRequiresSignIn() throws Exception {
        answer(null, "{\"given\": true}")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));

        assertThat(asOwner().queryForList(ROWS, EMAIL)).isEmpty();
    }

    // What the sign-in does on the day a user comes of age.
    private void theQuestionWaitsForAnAnswer() {
        asOwner().update("UPDATE core.app_user SET statistics_consent_question_pending = true WHERE email = ?", EMAIL);
    }

    private ResultActions answer(Cookie cookie, String body) throws Exception {
        MockHttpServletRequestBuilder request = put(CONSENT)
                .with(AntiForgery.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (cookie != null) {
            request.cookie(cookie);
        }
        return mockMvc.perform(request);
    }
}
