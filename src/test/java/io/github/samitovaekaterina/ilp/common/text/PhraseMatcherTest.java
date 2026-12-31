package io.github.samitovaekaterina.ilp.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.text.PhraseMatcher.Match;
import java.util.List;
import org.junit.jupiter.api.Test;

class PhraseMatcherTest {

    @Test
    void aPhraseIsFoundWhateverTheCaseAndItsPlaceIsThatOfTheText() {
        String text = "Use the PAST Simple, please.";

        assertThat(found(text, "past simple")).containsExactly(new Match("past simple", 8, 19));
        assertThat(text.substring(8, 19)).isEqualTo("PAST Simple");
        assertThat(found("use the past simple", "Past SIMPLE")).containsExactly(new Match("Past SIMPLE", 8, 19));
    }

    @Test
    void aWordInsideAnotherWordIsNotFound() {
        assertThat(found("The adverb is verbal: proverbs, verbs.", "verb")).isEmpty();
        assertThat(found("An informal form.", "form")).containsExactly(new Match("form", 12, 16));
        assertThat(found("b2b and B2", "b2")).containsExactly(new Match("b2", 8, 10));
        assertThat(found("Поставьте слово в нужные падежи. Назовите ПАДЕЖ.", "падеж"))
                .containsExactly(new Match("падеж", 42, 47));
    }

    @Test
    void bothApostrophesAreOneCharacter() {
        assertThat(found("whose or who’s, please", "who's")).containsExactly(new Match("who's", 9, 14));
        assertThat(found("whose or who's, please", "who’s")).containsExactly(new Match("who’s", 9, 14));
        assertThat(found("whose or who＇s", "who's")).containsExactly(new Match("who's", 9, 14));
    }

    @Test
    void anApostropheIsKeptOnlyBetweenTwoLetters() {
        assertThat(found("Mark the 'verb' here.", "verb")).containsExactly(new Match("verb", 10, 14));
        assertThat(found("the students' books", "students")).containsExactly(new Match("students", 4, 12));
        assertThat(found("the students’ books", "students books")).containsExactly(new Match("students books", 4, 19));
        assertThat(found("in the 90's and 5'10", "90s", "510"))
                .containsExactly(new Match("90s", 7, 11), new Match("510", 16, 20));
        assertThat(found("rock'n'roll", "rock", "n", "roll", "rock n roll")).isEmpty();
        assertThat(found("o''clock", "oclock")).containsExactly(new Match("oclock", 0, 8));
        assertThat(found("' ' '", "'")).isEmpty();
    }

    @Test
    void aSignIsASpaceAndSeveralSpacesAreOne() {
        assertThat(found("Yes-No   questions?", "yes/no questions"))
                .containsExactly(new Match("yes/no questions", 0, 18));
        assertThat(found("Make WH-questions.", "wh questions", "wh-questions"))
                .containsExactly(new Match("wh questions", 5, 17), new Match("wh-questions", 5, 17));
        assertThat(found("a_b", "a b")).containsExactly(new Match("a b", 0, 3));
    }

    @Test
    void thePlusSignIsAWordOfItsOwn() {
        assertThat(found("Verb+ing or VERB + ING", "verb + ing"))
                .containsExactly(new Match("verb + ing", 0, 8), new Match("verb + ing", 12, 22));
        assertThat(found("Change the verbs for the nouns.", "verbs + for")).isEmpty();
        assertThat(found("the verbs + for", "verbs for")).isEmpty();
        assertThat(found("a ++ b", "+")).containsExactly(new Match("+", 2, 3), new Match("+", 3, 4));
        assertThat(found("a ＋ b", "a + b")).containsExactly(new Match("a + b", 0, 5));
    }

    @Test
    void theTextIsReadInItsCompatibilityFormAndThePlaceStaysThatOfTheGivenText() {
        // One character of the text is two letters of the form: the places after it are not moved.
        assertThat(found("ﬁnd the ﬁrst verb", "verb", "find"))
                .containsExactly(new Match("find", 0, 3), new Match("verb", 13, 17));
        assertThat(found("Ｆｕｌｌ ｗｉｄｔｈ", "full width")).containsExactly(new Match("full width", 0, 10));
        // A letter outside the basic plane takes two places of a Java string.
        assertThat(found("a 𝐯𝐞𝐫𝐛 b", "verb")).containsExactly(new Match("verb", 2, 10));
        assertThat(found("ｶﾞ", "ガ")).containsExactly(new Match("ガ", 0, 2));
        assertThat(found("x² and Brand™", "x2", "brandtm"))
                .containsExactly(new Match("x2", 0, 2), new Match("brandtm", 7, 13));
    }

    @Test
    void aMarkBelongsToTheLetterBeforeItAndDoesNotOpenAWord() {
        assertThat(found("un cafe\u0301 noir", "café")).containsExactly(new Match("café", 3, 8));
        assertThat(found("un café noir", "cafe\u0301")).containsExactly(new Match("cafe\u0301", 3, 7));
        assertThat(PhraseMatcher.normalized("\u0301 =\u0338 a")).isEqualTo("a");
        assertThat(found("q\u0303's", "q\u0303's")).containsExactly(new Match("q\u0303's", 0, 4));
        assertThat(PhraseMatcher.normalized("Q\u0303's")).isEqualTo("q\u0303's");
        // Without its case this letter is a plain one, and the mark after it makes one letter with it.
        assertThat(PhraseMatcher.normalized("İ\u0301stanbul")).isEqualTo("ístanbul");
        // The form of this letter is a space and a mark: the mark is left without a letter.
        assertThat(PhraseMatcher.normalized("a\u037A b")).isEqualTo("a b");
    }

    @Test
    void aSignThatStandsForSeveralWordsGivesThemAllItsPlace() {
        assertThat(PhraseMatcher.normalized("½")).isEqualTo("1 2");
        assertThat(found("add ½ cup", "1 2", "2 cup")).containsExactly(new Match("1 2", 4, 5));
        assertThat(found("add ½ cup", "2")).containsExactly(new Match("2", 4, 5));
    }

    @Test
    void aWordBesideACharacterThatGivesAnotherWordKeepsThePlaceOfItsOwnCharacters() {
        // A number or a letter in brackets is one character: a sign, a word and a sign.
        assertThat(found("⑴Grammar", "grammar")).containsExactly(new Match("grammar", 1, 8));
        assertThat(found("⒜Grammar", "grammar")).containsExactly(new Match("grammar", 1, 8));
        assertThat(found("Grammar⑴", "grammar")).containsExactly(new Match("grammar", 0, 7));
        assertThat(found("verb⑴noun", "verb", "1", "noun"))
                .containsExactly(new Match("verb", 0, 4), new Match("1", 4, 5), new Match("noun", 5, 9));
        assertThat(found("⑴Grammar⑵Vocabulary", "grammar", "vocabulary"))
                .containsExactly(new Match("grammar", 1, 8), new Match("vocabulary", 9, 19));
        assertThat(found("⑴Grammar⑵Vocabulary", "1 grammar 2 vocabulary"))
                .containsExactly(new Match("1 grammar 2 vocabulary", 0, 19));
        // A word that takes a part of such a character holds the whole character, and so does its neighbour.
        assertThat(found("x½y", "x1", "2y")).containsExactly(new Match("x1", 0, 2), new Match("2y", 1, 3));
        // What is dropped at the edge of a word is outside its place.
        assertThat(found("verb'⑴", "verb")).containsExactly(new Match("verb", 0, 4));
        assertThat(found("⑴\u0301verb\u00AD⑵", "verb")).containsExactly(new Match("verb", 2, 6));
    }

    @Test
    void theCaseIsDroppedAsJavaDropsItWhenItIgnoresTheCase() {
        assertThat(found("ΟΔΟΣ και οδος", "οδός".replace("ό", "ο"))).hasSize(2);
        // A letter whose capital is two letters stays itself, as it does for Java.
        assertThat(found("Straße", "STRASSE")).isEmpty();
        assertThat(found("STRAẞE", "straße")).hasSize(1);
        assertThat(found("İstanbul", "istanbul")).hasSize(1);
    }

    @Test
    void ofThePlacesThatShareAWordTheLongestStays() {
        assertThat(found(
                        "the present perfect continuous",
                        "present perfect",
                        "present perfect continuous",
                        "continuous"))
                .containsExactly(new Match("present perfect continuous", 4, 30));
        assertThat(found(
                        "present perfect and continuous",
                        "present perfect",
                        "present perfect continuous",
                        "continuous"))
                .containsExactly(new Match("present perfect", 0, 15), new Match("continuous", 20, 30));
        // The length is counted in words, not in characters.
        assertThat(found("a b c internationalization", "a b c", "c internationalization"))
                .containsExactly(new Match("a b c", 0, 5));
        // The longest is not the first one here.
        assertThat(found("a b c d", "a b", "b c d")).containsExactly(new Match("b c d", 2, 7));
        assertThat(found("a b c d", "b c d", "a b")).containsExactly(new Match("b c d", 2, 7));
    }

    @Test
    void ofEqualPlacesThatShareAWordTheFirstStays() {
        assertThat(found("a b c", "b c", "a b")).containsExactly(new Match("a b", 0, 3));
        assertThat(found("a b c", "a b", "b c")).containsExactly(new Match("a b", 0, 3));
        assertThat(found("a a a", "a a")).containsExactly(new Match("a a", 0, 3));
    }

    @Test
    void thePlacesComeInTheOrderOfTheTextAndAPhraseIsFoundEveryTimeItStands() {
        assertThat(found("zeta, then alpha beta, then zeta", "alpha beta", "zeta"))
                .containsExactly(new Match("zeta", 0, 4), new Match("alpha beta", 11, 21), new Match("zeta", 28, 32));
    }

    @Test
    void aCharacterWithoutAWidthDoesNotCutAWord() {
        // A soft hyphen, a zero-width joiner and a zero-width space.
        assertThat(found("Choose the prepo\u00ADsition.", "preposition"))
                .containsExactly(new Match("preposition", 11, 23));
        assertThat(found("a verb\u00AD here", "verb")).containsExactly(new Match("verb", 2, 6));
        assertThat(found("\u00ADverb", "verb")).containsExactly(new Match("verb", 1, 5));
        assertThat(found("ad\u200Dverbs", "verbs")).isEmpty();
        assertThat(PhraseMatcher.normalized("who\u00AD’s a\u200Bb \u00AD c\u00AD+"))
                .isEqualTo("who's ab c +");
        assertThat(found("pre\u00ADposition", "pre\u200Dposition"))
                .containsExactly(new Match("pre\u200Dposition", 0, 12));
    }

    @Test
    void aPhraseGivenTwiceIsFoundOnce() {
        assertThat(found("a verb", "verb", "verb", "VERB"))
                .containsExactly(new Match("verb", 2, 6), new Match("VERB", 2, 6));
    }

    @Test
    void aPhraseWithoutAWordAndAnEmptyTextFindNothing() {
        assertThat(found("!!! ' ... \u0301", "", "!!!", "'", "\u0301", " ")).isEmpty();
        assertThat(found("", "verb")).isEmpty();
        assertThat(found("verb")).isEmpty();
        assertThat(found("a verb", "verb", "")).containsExactly(new Match("verb", 2, 6));
    }

    @Test
    void theCommonFormOfATextIsItsWordsWithSingleSpaces() {
        assertThat(PhraseMatcher.normalized("  Who’s   THERE?! (ﬁne) ")).isEqualTo("who's there fine");
        assertThat(PhraseMatcher.normalized("Verb+ing")).isEqualTo("verb + ing");
        assertThat(PhraseMatcher.normalized("...")).isEmpty();
    }

    @Test
    void theListOfPlacesCannotBeChanged() {
        List<Match> places = found("a verb", "verb");

        assertThat(places).isUnmodifiable();
    }

    private static List<Match> found(String text, String... phrases) {
        return new PhraseMatcher(List.of(phrases)).findIn(text);
    }
}
