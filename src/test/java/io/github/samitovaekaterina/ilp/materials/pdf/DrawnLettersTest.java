package io.github.samitovaekaterina.ilp.materials.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DrawnLettersTest {

    // The letters of the text, the printed runs around the drawn places, the letters of each place.
    @ParameterizedTest
    @CsvSource({
        "Ican, |can, I",
        "canI, can|, I",
        "cant, c|nt, a",
        "IcanI, |can|, I|I",
        "I, |, I",
        // The same letters are printed and drawn: each place has a letter of its own.
        "aaaaa, a|a|a, a|a",
        "abab, |b|b, a|a",
        // A line under the word is painted among its letters and stands for none.
        "Ican, |c|an, I|",
        "aab, a|ab, ''",
        "aIbI, a|b|, I|I",
        "xaa, x|a|a, |",
        "II, |I|, |I",
        "aa, a|a|, |"
    })
    void theLettersThatAreNotPrintedStandInTheDrawnPlaces(String letters, String printed, String missing) {
        assertThat(DrawnLetters.between(letters, List.of(printed.split("\\|", -1))))
                .containsExactly(missing.split("\\|", -1));
    }

    @ParameterizedTest
    @CsvSource({"can, |dan", "can, dan|", "can, c|x|n", "ab, a|b|b", "aba, ab|ba", "a, a|a"})
    void otherPrintedLettersDoNotBelongToTheText(String letters, String printed) {
        assertThat(DrawnLetters.between(letters, List.of(printed.split("\\|", -1))))
                .isEmpty();
    }

    // The figures, the letters of the place, the letters before it, the words of the text, the letters of each figure.
    @ParameterizedTest
    @CsvSource({
        "2, II, 0, I|I, I|I",
        "3, can, 0, can, c|a|n",
        "1, can, 0, can, can",
        "2, Ican, 0, I|can, I|can",
        "2, dgo, 2, and|go|on, d|go",
        "2, Igo, 3, and|I|go, I|go",
        "2, can, 0, can, can",
        "1, Ican, 0, I|can, Ican",
        "2, cango, 0, can|go|on, can|go",
        "2, e\u0301a, 0, e\u0301a, e\u0301|a"
    })
    void theLettersAreDividedByCharactersOrByWords(
            int figures, String letters, int before, String words, String divided) {
        assertThat(DrawnLetters.dividedBetween(figures, letters, before, List.of(words.split("\\|"))))
                .containsExactly(divided.split("\\|"));
    }
}
