package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.security.TeacherAddresses;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.server.PathContainer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.util.pattern.PathPatternParser;

class TeacherAddressesIT extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext context;

    private TestUsers users;

    private Cookie learner;

    @BeforeEach
    void aLearnerIsSignedIn() throws Exception {
        users = new TestUsers(mockMvc, "teacher-addresses.test");
        learner = users.learner("lena");
    }

    @AfterEach
    void removeTheLearner() {
        users.removeAll();
    }

    @Test
    void everyAddressOfTheListRefusesAVisitorAndAUserWhoDoesNotTeach() throws Exception {
        List<String> paths = TeacherAddresses.paths().stream()
                .map(pattern -> pattern.replace("*", "x"))
                .toList();

        assertThat(new AddressesOfARole(mockMvc, learner).notRefused(paths)).isEmpty();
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

    private static boolean matches(String pattern, String path) {
        return PathPatternParser.defaultInstance.parse(pattern).matches(PathContainer.parsePath(path));
    }
}
