package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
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
    void theEdgesOfANameAreExactlyTheSpacesOfUnicode() {
        // Unicode's own list of spaces, the property White_Space, read by another part of Java than the rule.
        Pattern space = Pattern.compile("\\p{IsWhite_Space}");
        List<String> spaces = new ArrayList<>();
        List<String> wrong = new ArrayList<>();
        for (int character = 0; character <= Character.MAX_CODE_POINT; character++) {
            String sign = Character.toString(character);
            boolean isSpace = space.matcher(sign).matches();
            if (isSpace) {
                spaces.add(codeOf(character));
            }
            String expected = isSpace ? "Anna" : sign + "Anna" + sign;
            if (!expected.equals(DisplayName.checked("displayName", sign + "Anna" + sign, faults))) {
                wrong.add(codeOf(character));
            }
        }

        assertThat(wrong).isEmpty();
        assertThat(faults).isEmpty();
        // The property has had these 25 signs since Unicode 6.3: an empty list would make the check above say nothing.
        assertThat(spaces).hasSize(25).contains("U+0020", "U+0085", "U+00A0", "U+3000");
    }

    @Test
    void aNameOfOneSignIsEmptyExactlyWhenTheSignIsASpaceAnInvisibleSignOrAControlSign() {
        // The categories of Unicode, read by the pattern: Cf for the signs that steer the text, Cc for control signs.
        Pattern invisible = Pattern.compile("[\\p{IsWhite_Space}\\p{Cf}\\p{Cc}]");
        List<String> wrong = new ArrayList<>();
        for (int character = 0; character <= Character.MAX_CODE_POINT; character++) {
            String sign = Character.toString(character);
            List<Violation> found = new ArrayList<>();
            String kept = DisplayName.checked("displayName", sign, found);
            boolean empty = invisible.matcher(sign).matches();
            boolean asExpected = empty
                    ? kept == null && found.equals(List.of(new Violation("displayName", "not-blank")))
                    : sign.equals(kept) && found.isEmpty();
            if (!asExpected) {
                wrong.add(codeOf(character));
            }
        }

        assertThat(wrong).isEmpty();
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

    private static String codeOf(int character) {
        return String.format("U+%04X", character);
    }

    @Test
    void aLongNameIsCutToAHundredCharactersAsAUserSeesThem() {
        assertThat(DisplayName.shortened("a".repeat(100))).isEqualTo("a".repeat(100));
        assertThat(DisplayName.shortened("a".repeat(101))).isEqualTo("a".repeat(100));
        assertThat(DisplayName.shortened("\uD83D\uDE00".repeat(100))).isEqualTo("\uD83D\uDE00".repeat(100));
        assertThat(DisplayName.shortened("\uD83D\uDE00".repeat(101))).isEqualTo("\uD83D\uDE00".repeat(100));
    }

    @Test
    void theSpacesAtTheEdgesAreNotCountedWhenANameIsCut() {
        assertThat(DisplayName.shortened("\u00A0 " + "a".repeat(100) + " \t")).isEqualTo("a".repeat(100));
    }

    @Test
    void aSpaceLeftAtTheEndByTheCutIsTakenAwayByTheCheck() {
        String cut = DisplayName.shortened("a".repeat(99) + " b");

        assertThat(DisplayName.checked("name", cut, faults)).isEqualTo("a".repeat(99));
        assertThat(faults).isEmpty();
    }
}
