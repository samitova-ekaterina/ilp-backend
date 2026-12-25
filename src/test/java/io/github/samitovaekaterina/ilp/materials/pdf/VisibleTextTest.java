package io.github.samitovaekaterina.ilp.materials.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class VisibleTextTest {

    // The last one takes two places in a text.
    @ParameterizedTest
    @ValueSource(
            strings = {
                " ",
                "\t",
                "\n",
                "\u0085",
                "\u00A0",
                "\u2007",
                "\u202F",
                "\u3000",
                "\u200B",
                "\uFEFF",
                "\u00AD",
                "\uDB40\uDC01"
            })
    void spacesControlsAndMarksWithoutAWidthAreInvisible(String character) {
        assertThat(VisibleText.isVisible(character)).isFalse();
        assertThat(VisibleText.withoutInvisible(character + "a" + character + "b"))
                .isEqualTo("ab");
        assertThat(VisibleText.withoutInvisibleEnds(character + character + "a" + character + "b" + character))
                .isEqualTo("a" + character + "b");
        assertThat(VisibleText.withoutInvisibleEnds(character + character)).isEmpty();
    }

    @Test
    void lettersSignsAndPicturesAreVisible() {
        for (String text : new String[] {"a", ".", "\u0301", "\uD83D\uDE00"}) {
            assertThat(VisibleText.isVisible(text)).isTrue();
            assertThat(VisibleText.withoutInvisible(text)).isEqualTo(text);
            assertThat(VisibleText.withoutInvisibleEnds(text)).isEqualTo(text);
        }
        assertThat(VisibleText.isVisible("")).isFalse();
    }
}
