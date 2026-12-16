package io.github.samitovaekaterina.ilp.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPatternParser;

// Read directly: a context of Spring reads the list once, when it is made, and would not see a list changed later.
class TeacherAddressesTest {

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/api/v1/groups",
                "/api/v1/groups/23456789AB",
                "/api/v1/groups/23456789AB/invitations",
                "/api/v1/groups/23456789AB/invitations/current",
                "/api/v1/groups/23456789AB/members/CDEFGHJKMN"
            })
    void theAddressesOfTheGroupsOfATeacherAreInTheList(String path) {
        assertThat(inTheList(path)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/api/v1/groups/23456789AB/membership",
                "/api/v1/learning-links",
                "/api/v1/users/me/learning",
                "/api/v1/users/me/teaching",
                "/api/v1/users/me",
                "/api/v1/languages"
            })
    void anyOtherAddressIsNotInTheList(String path) {
        assertThat(inTheList(path)).isFalse();
    }

    private static boolean inTheList(String path) {
        PathContainer container = PathContainer.parsePath(path);
        return TeacherAddresses.paths().stream()
                .anyMatch(pattern ->
                        PathPatternParser.defaultInstance.parse(pattern).matches(container));
    }
}
