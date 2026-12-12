package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class DisplayNameTest {

    private final List<Violation> faults = new ArrayList<>();

    @Test
    void aNameIsKeptWithoutTheSpacesAtItsEdges() {
        assertThat(DisplayName.checked("displayName", "  Anna Petrova \t", faults))
                .isEqualTo("Anna Petrova");
        assertThat(faults).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\t\n", " "})
    void aNameThatIsNotFilledInGivesNothingAndIsNamedWithItsField(String name) {
        assertThat(DisplayName.checked("name", name, faults)).isNull();
        assertThat(faults).containsExactly(new Violation("name", "not-blank"));
    }

    @Test
    void aNameOfOneHundredCharactersIsKeptAndOneMoreCharacterIsTooMany() {
        // One such sign takes two units of a Java string, and a person sees it as one character.
        String sign = "🌿";

        assertThat(DisplayName.checked("displayName", sign.repeat(100), faults)).isEqualTo(sign.repeat(100));
        assertThat(faults).isEmpty();

        assertThat(DisplayName.checked("displayName", sign.repeat(101), faults)).isNull();
        assertThat(faults).containsExactly(new Violation("displayName", "size"));
    }

    @Test
    void aMissingNameIsTheReasonOfAFieldThatIsNotFilledIn() {
        assertThat(DisplayName.missing("displayName")).isEqualTo(new Violation("displayName", "not-blank"));
    }
}
