package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.samitovaekaterina.ilp.common.security.TeacherAddresses;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.PathContainer;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.pattern.PathPatternParser;

class TeacherAddressesIT extends IntegrationTestBase {

    // Without TRACE: Spring Security rejects it before any rule is applied.
    private static final List<HttpMethod> EVERY_METHOD = List.of(
            HttpMethod.GET,
            HttpMethod.HEAD,
            HttpMethod.POST,
            HttpMethod.PUT,
            HttpMethod.PATCH,
            HttpMethod.DELETE,
            HttpMethod.OPTIONS);

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext context;

    private TestPeople people;

    private Cookie learner;

    @BeforeEach
    void aLearnerIsSignedIn() throws Exception {
        people = new TestPeople(mockMvc, "teacher-addresses.test");
        learner = people.learner("lena");
    }

    @AfterEach
    void removeTheLearner() {
        people.removeAll();
    }

    @Test
    void everyAddressOfTheListRefusesAVisitorAndAPersonWhoDoesNotTeach() throws Exception {
        List<String> wrong = new ArrayList<>();

        for (String pattern : TeacherAddresses.paths()) {
            String path = pattern.replace("*", "x");
            for (HttpMethod method : EVERY_METHOD) {
                expect(method, path, null, "401 auth.unauthenticated", wrong);
                expect(method, path, learner, "403 auth.forbidden", wrong);
            }
        }

        assertThat(wrong).isEmpty();
    }

    @Test
    void everyAddressOfTheGroupsIsInTheList() {
        List<String> ofGroups = MappedPaths.of(context).stream()
                .filter(path -> path.startsWith("/api/v1/groups"))
                .toList();
        // The list must really hold the addresses of the groups, or the check below would check nothing.
        assertThat(ofGroups)
                .contains(
                        "/api/v1/groups",
                        "/api/v1/groups/x",
                        "/api/v1/groups/x/invitations",
                        "/api/v1/groups/x/invitations/current",
                        "/api/v1/groups/x/members/x");

        List<String> outsideTheList = ofGroups.stream()
                .filter(path -> TeacherAddresses.paths().stream().noneMatch(pattern -> matches(pattern, path)))
                .toList();

        // Leaving a group is for anyone signed in: the one address of the groups outside the list.
        assertThat(outsideTheList).containsExactly("/api/v1/groups/x/membership");
    }

    // The anti-forgery token is sent, so that a refusal can only be about the sign-in or the role.
    private void expect(HttpMethod method, String path, Cookie session, String expected, List<String> wrong)
            throws Exception {
        MockHttpServletRequestBuilder asked = request(method, path).with(AntiForgery.token());
        if (session != null) {
            asked.cookie(session);
        }
        MockHttpServletResponse answer = mockMvc.perform(asked).andReturn().getResponse();
        String body = answer.getContentAsString();
        // The answer to HEAD has no body: its status alone is compared.
        String name = body.isBlank()
                ? expected.substring(4)
                : JSON.readTree(body).path("code").asText();
        String got = answer.getStatus() + " " + name;
        if (!got.equals(expected)) {
            wrong.add(method + " " + path + (session == null ? " without sign-in" : " of a learner") + " -> " + got);
        }
    }

    private static boolean matches(String pattern, String path) {
        return PathPatternParser.defaultInstance.parse(pattern).matches(PathContainer.parsePath(path));
    }
}
