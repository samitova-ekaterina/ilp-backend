package io.github.samitovaekaterina.ilp;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.reference.TestPolicyVersions;
import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * People of a test with the database, registered and signed in through the API as the screen does it. Every test class
 * gives its own domain of addresses, so the removal after a test takes only its own people.
 */
public final class TestPeople {

    public static final String PASSWORD = "a quiet walk before breakfast";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final MockMvc mockMvc;

    private final String domain;

    public TestPeople(MockMvc mockMvc, String domain) {
        this.mockMvc = mockMvc;
        this.domain = domain;
    }

    /** An adult learner from Lithuania with the screen in English: the cookie of the session of the registration. */
    public Cookie learner(String name) throws Exception {
        return registered(name, "learner");
    }

    /** A learner who has switched on "I teach": the session of the registration has the role from now on. */
    public Cookie teacher(String name) throws Exception {
        Cookie session = learner(name);
        send(put("/api/v1/users/me/teaching"), session, null).andExpect(status().isNoContent());
        return session;
    }

    /** An adult who registered as a teacher and does not learn: the cookie of the session of the registration. */
    public Cookie onlyTeacher(String name) throws Exception {
        return registered(name, "teacher");
    }

    /** One more session of a person registered before, as a sign-in on another device begins it. */
    public Cookie signIn(String name) throws Exception {
        return send(post("/api/v1/sessions"), null, Map.of("email", emailOf(name), "password", PASSWORD))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
    }

    private Cookie registered(String name, String role) throws Exception {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("email", emailOf(name));
        form.put("password", PASSWORD);
        form.put("countryCode", "LT");
        form.put("ageGroup", "adult");
        form.put("role", role);
        form.put("acceptedPolicyVersion", TestPolicyVersions.inForce(mockMvc));
        form.put("statisticsConsent", false);
        form.put("interfaceLanguage", "en");
        form.put("timeZone", "Europe/Vilnius");
        return send(post("/api/v1/users"), null, form)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getCookie("SESSION");
    }

    public String emailOf(String name) {
        return name + "@" + domain;
    }

    public Long idOf(String name) {
        return IntegrationTestBase.asOwner()
                .queryForObject("SELECT id FROM core.app_user WHERE email = ?", Long.class, emailOf(name));
    }

    /** With the session, when there is one, and with the anti-forgery token; a body is sent as JSON. */
    public ResultActions send(MockHttpServletRequestBuilder request, Cookie session, Object body) throws Exception {
        if (session != null) {
            request.cookie(session);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body));
        }
        return mockMvc.perform(request.with(AntiForgery.token()));
    }

    /** The people of the domain with everything of theirs; the sessions of every test go too. */
    public void removeAll() {
        IntegrationTestBase.asOwner().update("DELETE FROM core.spring_session");
        // The links first: a teacher removed before a learner would leave an open link without its teacher.
        IntegrationTestBase.asOwner()
                .update(
                        "DELETE FROM core.learning_link WHERE learner_user_id IN (SELECT id FROM core.app_user"
                                + " WHERE email LIKE ?)",
                        "%@" + domain);
        IntegrationTestBase.asOwner().update("DELETE FROM core.app_user WHERE email LIKE ?", "%@" + domain);
    }
}
