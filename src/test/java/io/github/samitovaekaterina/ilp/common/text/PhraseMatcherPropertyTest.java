package io.github.samitovaekaterina.ilp.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.text.PhraseMatcher.Match;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class PhraseMatcherPropertyTest {

    // The same seed gives the same texts, so a failing case is repeated by its number.
    private static final long SEED = 20261231L;

    private static final int CASES = 5000;

    // Letters, signs and marks whose compatibility form differs from them, besides the plain ones.
    private static final String[] PIECES = {
        "a", "B", "verb", "Past", "simple", "é", "e\u0301", "q\u0303", "\u0301", "\u0338", "ﬁ", "ǆ", "Ａ", "ｂ", "ｶ", "ﾞ",
        "ガ", "か", "゛", "ᄀ", "ᅡ", "ᆨ", "각", "Σ", "ς", "İ", "ß", "\u037A", "ŉ", "½", "²", "①", "™", "㎏", "𝐯", "𝟗", "я",
        "Ё", "7", "'", "’", "＇", "+", "＋", "⁺", " ", "\u00A0", "\t", "-", "/", ".", ",", "?", "(", ")", "=", "_",
        "\u00AD", "\u200B", "\u200D"
    };

    @Test
    void theWordsOfATextAreThoseOfItsCompatibilityForm() {
        Random random = new Random(SEED);
        for (int number = 0; number < CASES; number++) {
            String text = textFrom(random, 1 + random.nextInt(12));

            assertThat(PhraseMatcher.normalized(text))
                    .as("seed %d, case %d: %s", SEED, number, text)
                    .isEqualTo(PhraseMatcher.normalized(Normalizer.normalize(text, Normalizer.Form.NFKC)));
        }
    }

    @Test
    void theCommonFormOfACommonFormIsItself() {
        Random random = new Random(SEED);
        for (int number = 0; number < CASES; number++) {
            String text = textFrom(random, 1 + random.nextInt(12));
            String form = PhraseMatcher.normalized(text);

            assertThat(PhraseMatcher.normalized(form))
                    .as("seed %d, case %d: %s", SEED, number, text)
                    .isEqualTo(form);
        }
    }

    @Test
    void thePlaceOfAFoundPhraseIsInTheTextAndHoldsTheWordsOfThePhrase() {
        Random random = new Random(SEED);
        int found = 0;
        for (int number = 0; number < CASES; number++) {
            String text = textFrom(random, 4 + random.nextInt(20));
            List<String> phrases = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                phrases.add(textFrom(random, 1 + random.nextInt(3)));
            }
            for (Match match : new PhraseMatcher(phrases).findIn(text)) {
                found++;
                assertThat(match.start())
                        .as("seed %d, case %d: %s in %s", SEED, number, phrases, text)
                        .isBetween(0, match.end() - 1);
                assertThat(match.end())
                        .as("seed %d, case %d: %s in %s", SEED, number, phrases, text)
                        .isLessThanOrEqualTo(text.length());
                assertThat(" " + PhraseMatcher.normalized(text.substring(match.start(), match.end())) + " ")
                        .as("seed %d, case %d: %s of %s in %s", SEED, number, match, phrases, text)
                        .contains(" " + PhraseMatcher.normalized(match.phrase()) + " ");
            }
        }
        // The generator must not pass by finding nothing.
        assertThat(found).isGreaterThan(CASES / 10);
    }

    private static String textFrom(Random random, int pieces) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < pieces; i++) {
            text.append(PIECES[random.nextInt(PIECES.length)]);
        }
        return text.toString();
    }
}
