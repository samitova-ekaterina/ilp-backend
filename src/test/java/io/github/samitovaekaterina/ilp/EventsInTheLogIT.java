package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.reference.TestPolicyVersions;
import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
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

@ExtendWith(OutputCaptureExtension.class)
class EventsInTheLogIT extends IntegrationTestBase {

    private static final String EMAIL = "anna.learner@events-in-the-log.test";

    private static final String PASSWORD = "a quiet walk before breakfast";

    private static final String WRONG_PASSWORD = "a loud run after the supper";

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    private Cookie session;

    private Long idOfTheUser;

    @BeforeEach
    void aUserRegisters() throws Exception {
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
        session = mockMvc.perform(post("/api/v1/users")
                        .with(AntiForgery.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(form)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
        idOfTheUser = asOwner().queryForObject("SELECT id FROM core.app_user WHERE email = ?", Long.class, EMAIL);
    }

    @AfterEach
    void removeWhatTheTestAdded() {
        asOwner().update("DELETE FROM core.failed_attempt");
        asOwner().update("DELETE FROM core.spring_session");
        asOwner().update("DELETE FROM core.app_user WHERE email LIKE '%@events-in-the-log.test'");
    }

    @Test
    void aRegistrationIsAnEventAndItsRequestLineCarriesTheNumberOfTheNewUser(CapturedOutput output) {
        assertThat(output).contains("registration: user " + idOfTheUser);
        assertThat(output).containsPattern("POST /api/v1/users -> 201 in \\d+ ms, user " + idOfTheUser + "\\b");
    }

    @Test
    void theRequestLineOfASignedInUserCarriesTheNumberOfTheUser(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/api/v1/users/me").cookie(session)).andExpect(status().isOk());

        assertThat(output).containsPattern("GET /api/v1/users/me -> 200 in \\d+ ms, user " + idOfTheUser + "\\b");
    }

    @Test
    void aSignInIsAnEventAndASignOutLineStillCarriesTheNumberOfWhoSignedOut(CapturedOutput output) throws Exception {
        Cookie second = signIn(PASSWORD)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
        mockMvc.perform(delete("/api/v1/sessions/current").cookie(second).with(AntiForgery.token()))
                .andExpect(status().isNoContent());

        assertThat(output).contains("sign-in: user " + idOfTheUser);
        assertThat(output).containsPattern("POST /api/v1/sessions -> 201 in \\d+ ms, user " + idOfTheUser + "\\b");
        assertThat(output)
                .containsPattern("DELETE /api/v1/sessions/current -> 204 in \\d+ ms, user " + idOfTheUser + "\\b");
    }

    @Test
    void aWrongPasswordIsARefusalWithTheNumberOfTheAccountAndItsRequestLineHasNoUser(CapturedOutput output)
            throws Exception {
        signIn(WRONG_PASSWORD).andExpect(status().isUnauthorized());

        assertThat(output).contains("sign-in refused: auth.invalid-credentials, user " + idOfTheUser);
        assertThat(output).containsPattern("POST /api/v1/sessions -> 401 in \\d+ ms");
        assertThat(output).doesNotContainPattern("POST /api/v1/sessions -> 401 in \\d+ ms, user");
    }

    @Test
    void neitherTheAddressNorAPasswordGetsIntoTheLog(CapturedOutput output) throws Exception {
        signIn(WRONG_PASSWORD).andExpect(status().isUnauthorized());
        signIn(PASSWORD).andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/users/me").cookie(session)).andExpect(status().isOk());

        assertThat(output)
                .doesNotContain("events-in-the-log.test")
                .doesNotContain("anna.learner")
                .doesNotContain(PASSWORD)
                .doesNotContain(WRONG_PASSWORD);
    }

    private ResultActions signIn(String password) throws Exception {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("email", EMAIL);
        form.put("password", password);
        return mockMvc.perform(post("/api/v1/sessions")
                .with(AntiForgery.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(form)));
    }
}
