package io.github.samitovaekaterina.ilp.materials.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PlacesOfCharactersTest {

    // The text, the signs, the part of the text; the first sign it stands for and the end of the last one.
    @ParameterizedTest
    @CsvSource({
        // The same letters: a space that is painted or not belongs to no word.
        "one two, o|n|e|t|w|o, 0, 3, 0, 3",
        "one two, o|n|e|t|w|o, 4, 7, 3, 6",
        "one two, o|n|e|' '|t|w|o, 4, 7, 4, 7",
        // One sign for two letters, on either side.
        "fi B, \uFB01| |B, 3, 4, 2, 3",
        "'\uFB01 B', f|i| |B, 0, 1, 0, 2",
        "'\uFB01 B', f|i| |B, 2, 3, 3, 4",
        "fin, \uFB01|n, 0, 1, 0, 0.5",
        "fin, \uFB01|n, 1, 3, 0.5, 2",
        // An accent apart from its letter.
        "caf\u00E9 x, c|a|f|e|\u0301|x, 0, 4, 0, 5",
        "caf\u00E9 x, c|a|f|e|\u0301|x, 5, 6, 5, 6",
        // Other letters: every character takes the same share.
        "one two, n|n|n|n|n|n|n, 4, 7, 4, 7",
        "ab, n|n|n, 1, 2, 1.5, 3",
        "cafe\u0301, n|n|n|n, 3, 5, 3, 4",
        "ab, n, 1, 2, 0.5, 1"
    })
    void aPartOfATextStandsForItsSigns(String text, String signs, int start, int end, double from, double to) {
        PlacesOfCharacters places = PlacesOfCharacters.of(text, List.of(signs.split("\\|", -1)), false);

        assertThat(places.start(start)).isEqualTo(from);
        assertThat(places.end(end)).isEqualTo(to);
    }

    @ParameterizedTest
    @CsvSource({
        "one two, n|n|n|n|n|n, 4, 7, 3, 6",
        "'one  two ', n|n|n, 0, 3, 0, 1.5",
        "one two, o|n|e|t|w|o, 4, 7, 3, 6"
    })
    void spacesPaintedApartTakeNoPlaceOfTheSigns(
            String text, String signs, int start, int end, double from, double to) {
        PlacesOfCharacters places = PlacesOfCharacters.of(text, List.of(signs.split("\\|", -1)), true);

        assertThat(places.start(start)).isEqualTo(from);
        assertThat(places.end(end)).isEqualTo(to);
    }

    @Test
    void aTextWithoutLettersStandsForAllItsSigns() {
        PlacesOfCharacters places = PlacesOfCharacters.of("", List.of("", ""), false);

        assertThat(places.start(0)).isZero();
        assertThat(places.end(0)).isEqualTo(2);
    }
}
