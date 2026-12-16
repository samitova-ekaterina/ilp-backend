package io.github.samitovaekaterina.ilp;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The counting of words and sentences, the forbidden words and the dashes that the checks of all descriptions share.
 */
final class DescriptionTexts {

    static final int EM_DASH = 0x2014;

    static final int EN_DASH = 0x2013;

    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?])\\s+(?=[A-Z\"(])");

    private static final Pattern LETTER_OR_DIGIT = Pattern.compile("[\\p{L}\\p{N}]");

    // "This method" and the like open a description about itself; "personal" is another word and stays.
    private static final Pattern FORBIDDEN = Pattern.compile(
            "(?i:\\b(person|persons|people)\\b)|\\bThis (method|class|endpoint)\\b|(?i:\\b(e\\.g|i\\.e)\\.)");

    private DescriptionTexts() {}

    static List<String> sentences(String text) {
        return Arrays.stream(SENTENCE_END.split(text))
                .filter(sentence -> !sentence.isBlank())
                .toList();
    }

    static long words(String text) {
        return Arrays.stream(text.split("\\s+"))
                .filter(word -> LETTER_OR_DIGIT.matcher(word).find())
                .count();
    }

    static String firstWord(String text) {
        String word = text.strip().split("\\s+")[0];
        int end = word.length();
        // A loop, not a pattern: a pattern anchored to the end of the word is retried from every position in it.
        while (end > 0 && !Character.isLetter(word.codePointBefore(end))) {
            end -= Character.charCount(word.codePointBefore(end));
        }
        return word.substring(0, end);
    }

    // A description says what it does: "Saves" or "Is" fits, "Return" and "Refuses" do not.
    static boolean opensWithAVerb(String text) {
        String first = firstWord(text);
        return first.endsWith("s") && !first.equals("Refuses");
    }

    static boolean hasForbiddenWord(String text) {
        return FORBIDDEN.matcher(text).find();
    }

    static boolean hasDash(String text) {
        return text.indexOf(EM_DASH) >= 0 || text.indexOf(EN_DASH) >= 0;
    }
}
