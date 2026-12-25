package io.github.samitovaekaterina.ilp.materials.pdf;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.function.ToIntFunction;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Says for which painted signs the characters of a text stand, counting in signs and their parts. */
final class PlacesOfCharacters {

    // As a user counts them: a letter with its accent is one, however many places it takes in the text.
    private static final Pattern ONE_CHARACTER = Pattern.compile("\\X");

    // How many characters stand before each place of the text.
    private final int[] before;

    // Where the character of a number begins, and where the one before that number ends.
    private final double[] starts;

    private final double[] ends;

    private PlacesOfCharacters(int[] before, double[] starts, double[] ends) {
        this.before = before;
        this.starts = starts;
        this.ends = ends;
    }

    /** Spreads the characters over the signs evenly, as nobody says which sign stands for which of them. */
    static PlacesOfCharacters evenly(String text, int signs) {
        return evenly(charactersBefore(text, character -> 1), text, signs);
    }

    private static PlacesOfCharacters evenly(int[] before, String text, int signs) {
        int all = before[text.length()];
        double[] places = new double[all + 1];
        for (int number = 0; number <= all; number++) {
            // Multiplied first: the end of the last character is then exactly the end of the last sign.
            places[number] = all == 0 ? 0 : (double) number * signs / all;
        }
        double[] ends = places;
        if (all == 0) {
            // A sign without a text of its own is a part of its word.
            ends = new double[] {signs};
        }
        return new PlacesOfCharacters(before, places, ends);
    }

    /**
     * Finds the signs by their own texts when the text has the same letters. The spaces and the way a letter is
     * written may differ. With other letters spreads the characters evenly. A space of the text then takes a place
     * too. It takes none when {@code spacesAreApart}, as the file has painted them beside the given signs.
     */
    static PlacesOfCharacters of(String text, List<String> signs, boolean spacesAreApart) {
        List<String> letters = signs.stream().map(PlacesOfCharacters::letters).toList();
        String all = String.join("", letters);
        if (all.isEmpty() || !all.equals(letters(text))) {
            return spacesAreApart
                    ? evenly(
                            charactersBefore(
                                    text,
                                    character -> Math.min(1, letters(character).length())),
                            text,
                            signs.size())
                    : evenly(text, signs.size());
        }
        double[] starts = new double[all.length() + 1];
        double[] ends = new double[all.length() + 1];
        int number = 0;
        for (int sign = 0; sign < letters.size(); sign++) {
            int length = letters.get(sign).length();
            for (int letter = 0; letter < length; letter++) {
                starts[number] = sign + (double) letter / length;
                ends[number + 1] = sign + (letter + 1.0) / length;
                number++;
            }
        }
        starts[number] = signs.size();
        return new PlacesOfCharacters(
                charactersBefore(text, character -> letters(character).length()), starts, ends);
    }

    double start(int place) {
        return starts[before[place]];
    }

    double end(int place) {
        return ends[before[place]];
    }

    private static int[] charactersBefore(String text, ToIntFunction<String> count) {
        int[] before = new int[text.length() + 1];
        Matcher character = ONE_CHARACTER.matcher(text);
        int counted = 0;
        while (character.find()) {
            counted += count.applyAsInt(character.group());
            Arrays.fill(before, character.start() + 1, character.end() + 1, counted);
        }
        return before;
    }

    static List<String> charactersOf(String text) {
        return ONE_CHARACTER.matcher(text).results().map(MatchResult::group).toList();
    }

    // One sign for "fi" and two signs, or a letter with its accent and the two apart, are the same letters.
    static String letters(String text) {
        return VisibleText.withoutInvisible(Normalizer.normalize(text, Normalizer.Form.NFKD));
    }
}
