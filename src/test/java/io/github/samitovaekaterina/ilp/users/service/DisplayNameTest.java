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

    @ParameterizedTest
    @ValueSource(
            strings = {
                "  Anna Petrova \t",
                "\u00A0Anna Petrova\u2007",
                "\u202FAnna Petrova\u3000",
                "\u0085Anna Petrova\u2028",
                "\u000BAnna Petrova\r"
            })
    void aNameIsKeptWithoutTheSpacesOfAnyKindAtItsEdges(String name) {
        assertThat(DisplayName.checked("displayName", name, faults)).isEqualTo("Anna Petrova");
        assertThat(faults).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {
                "",
                "   ",
                "\t\n",
                " ",
                "\u00A0",
                "\u2007",
                "\u202F",
                "\u00A0 \u2007\u202F",
                "\u200B",
                "\u2060\u00AD\uFEFF",
                "\u200B \u200B",
                "\u0085",
                "\u0001",
                "\u001C",
                "\u001D",
                "\u001E",
                "\u001F"
            })
    void aNameThatIsNotFilledInGivesNothingAndIsNamedWithItsField(String name) {
        assertThat(DisplayName.checked("name", name, faults)).isNull();
        assertThat(faults).containsExactly(new Violation("name", "not-blank"));
    }

    @Test
    void theSignsInsideANameAndTheInvisibleOnesAtItsEdgesStayAsTyped() {
        // The flag of England ends with signs that steer the text: cut at the edge, it would become a black flag.
        String flag = new String(new int[] {0x1F3F4, 0xE0067, 0xE0062, 0xE0065, 0xE006E, 0xE0067, 0xE007F}, 0, 7);

        assertThat(DisplayName.checked("displayName", "Anna " + flag, faults)).isEqualTo("Anna " + flag);
        assertThat(DisplayName.checked("displayName", "Anna\u00A0Petrova", faults))
                .isEqualTo("Anna\u00A0Petrova");
        assertThat(DisplayName.checked("displayName", "\u200BAnna", faults)).isEqualTo("\u200BAnna");
        assertThat(faults).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\u001C", "\u001D", "\u001E", "\u001F"})
    void theFourSeparatorSignsNextToANameStayAsTyped(String sign) {
        // Java takes these four control signs for spaces, Unicode does not: by the rule of names they stay.
        assertThat(DisplayName.checked("displayName", sign + "Anna" + sign, faults))
                .isEqualTo(sign + "Anna" + sign);
        assertThat(faults).isEmpty();
    }

    @Test
    void aNameOfOneHundredCharactersIsKeptAndOneMoreCharacterIsTooMany() {
        // One such sign takes two units of a Java string, and a user sees it as one character.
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
