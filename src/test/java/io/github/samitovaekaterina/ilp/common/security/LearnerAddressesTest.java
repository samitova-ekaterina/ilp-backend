package io.github.samitovaekaterina.ilp.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPatternParser;

// Read directly: a context of Spring reads the list once, when it is made, and would not see a list changed later.
class LearnerAddressesTest {

    @ParameterizedTest
    @CsvSource({
        "/api/v1/attempts, true",
        "/api/v1/attempts/current, true",
        "/api/v1/attempts/23456789AB/answer, true",
        "/api/v1/attempts-of-others, false",
        "/api/v1/learning-links, false",
        "/api/v1/materials, false",
        "/api/v1/users/me, false"
    })
    void onlyTheAttemptsAndWhatIsUnderThemAreInTheList(String path, boolean inTheList) {
        PathContainer container = PathContainer.parsePath(path);

        assertThat(LearnerAddresses.paths().stream()
                        .anyMatch(pattern ->
                                PathPatternParser.defaultInstance.parse(pattern).matches(container)))
                .isEqualTo(inTheList);
    }
}
