package io.github.samitovaekaterina.ilp.common.text;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds given words and phrases in a text as whole words, whatever the case and the form of the characters. */
public final class PhraseMatcher {

    private static final int APOSTROPHE = '\'';
    private static final int TYPOGRAPHIC_APOSTROPHE = '\u2019';
    private static final int PLUS = '+';

    // The words of a phrase in the common form, with every phrase given in that form: wh questions, wh-questions.
    private final Map<List<String>, Set<String>> phrasesByWords = new LinkedHashMap<>();

    /** Reads the phrases to look for. A phrase that has no word is never found. */
    public PhraseMatcher(Collection<String> phrases) {
        for (String phrase : phrases) {
            List<String> words = wordsOf(phrase).stream().map(Word::text).toList();
            if (!words.isEmpty()) {
                phrasesByWords
                        .computeIfAbsent(words, form -> new LinkedHashSet<>())
                        .add(phrase);
            }
        }
    }

    /**
     * Returns the places of the phrases in the text, in the order of the text. Of the places that share a word the
     * longest one stays, and of equal ones the first.
     */
    public List<Match> findIn(String text) {
        List<Word> words = wordsOf(text);
        List<Place> places = new ArrayList<>();
        for (List<String> phrase : phrasesByWords.keySet()) {
            for (int first = 0; first + phrase.size() <= words.size(); first++) {
                if (startsAt(words, first, phrase)) {
                    places.add(new Place(first, phrase));
                }
            }
        }
        places.sort(
                Comparator.comparingInt((Place place) -> -place.words().size()).thenComparingInt(Place::first));
        boolean[] taken = new boolean[words.size()];
        List<Place> kept = new ArrayList<>();
        for (Place place : places) {
            if (takes(taken, place)) {
                kept.add(place);
            }
        }
        kept.sort(Comparator.comparingInt(Place::first));
        List<Match> matches = new ArrayList<>();
        for (Place place : kept) {
            int start = words.get(place.first()).start();
            int end = words.get(place.first() + place.words().size() - 1).end();
            phrasesByWords.get(place.words()).forEach(phrase -> matches.add(new Match(phrase, start, end)));
        }
        return List.copyOf(matches);
    }

    /** Returns the words of the text in the form they are compared in, with single spaces between them. */
    public static String normalized(String text) {
        return String.join(" ", wordsOf(text).stream().map(Word::text).toList());
    }

    private static boolean startsAt(List<Word> words, int first, List<String> phrase) {
        for (int i = 0; i < phrase.size(); i++) {
            if (!words.get(first + i).text().equals(phrase.get(i))) {
                return false;
            }
        }
        return true;
    }

    // Takes the words of the place when none of them is taken yet, and tells whether it did.
    private static boolean takes(boolean[] taken, Place place) {
        int end = place.first() + place.words().size();
        for (int i = place.first(); i < end; i++) {
            if (taken[i]) {
                return false;
            }
        }
        for (int i = place.first(); i < end; i++) {
            taken[i] = true;
        }
        return true;
    }

    // Cuts the text where it stands, so the place of a word is a place of the given text, not of its common form.
    private static List<Word> wordsOf(String text) {
        List<Word> words = new ArrayList<>();
        int at = 0;
        while (at < text.length()) {
            int next = at + Character.charCount(text.codePointAt(at));
            Kind kind = kindOf(text, at, next);
            if (kind == Kind.PLUS) {
                words.add(new Word("+", at, next));
            } else if (kind == Kind.WORD) {
                int end = next;
                while (next < text.length()) {
                    int after = next + Character.charCount(text.codePointAt(next));
                    Kind following = kindOf(text, next, after);
                    boolean goesOn = switch (following) {
                        case WORD, MARK, APOSTROPHE, UNSEEN -> true;
                        case PLUS, SEPARATOR -> false;
                    };
                    if (!goesOn) {
                        break;
                    }
                    next = after;
                    end = following == Kind.WORD || following == Kind.MARK ? next : end;
                }
                addWords(words, text, at, end);
            }
            at = next;
        }
        return words;
    }

    // One character can hold a sign in NFKC, as the slash of ½: a word keeps the place of its own characters.
    private static void addWords(List<Word> words, String text, int start, int end) {
        StringBuilder word = new StringBuilder();
        int from = start;
        int to = start;
        int at = start;
        while (at < end) {
            int next = at + Character.charCount(text.codePointAt(at));
            int[] form = Normalizer.normalize(text.substring(at, next), Normalizer.Form.NFKC)
                    .codePoints()
                    .toArray();
            for (int character : form) {
                boolean isOfAWord = Character.isLetterOrDigit(character);
                if (isOfAWord || !word.isEmpty() && goesOn(character)) {
                    from = word.isEmpty() ? at : from;
                    // A mark is of the word; an apostrophe or an unseen character alone does not move its end.
                    to = isOfAWord || isMark(character) ? next : to;
                    word.appendCodePoint(character);
                } else if (!word.isEmpty()) {
                    words.add(new Word(inCommonForm(word), from, to));
                    word.setLength(0);
                }
            }
            at = next;
        }
        if (!word.isEmpty()) {
            words.add(new Word(inCommonForm(word), from, to));
        }
    }

    private static boolean goesOn(int character) {
        return isMark(character)
                || character == APOSTROPHE
                || character == TYPOGRAPHIC_APOSTROPHE
                || Character.getType(character) == Character.FORMAT;
    }

    // The characters of one word, as its characters in the text give them, in the form words are compared in.
    private static String inCommonForm(StringBuilder characters) {
        int[] composed = Normalizer.normalize(characters, Normalizer.Form.NFKC)
                .codePoints()
                .toArray();
        StringBuilder word = new StringBuilder();
        boolean afterALetter = false;
        boolean anApostropheWaits = false;
        for (int character : composed) {
            if (Character.getType(character) == Character.FORMAT) {
                continue;
            }
            boolean isApostrophe = character == APOSTROPHE || character == TYPOGRAPHIC_APOSTROPHE;
            if (!isApostrophe) {
                // An apostrophe is kept between two letters only: who's, but not 'verb', students' or 90's.
                if (anApostropheWaits && Character.isLetter(character)) {
                    word.appendCodePoint(APOSTROPHE);
                }
                // The case is dropped as String.equalsIgnoreCase drops it: a final sigma equals any other.
                word.appendCodePoint(Character.toLowerCase(Character.toUpperCase(character)));
            }
            anApostropheWaits = isApostrophe && afterALetter;
            // A mark belongs to the letter before it.
            afterALetter = !isApostrophe && !Character.isDigit(character);
        }
        return composed(word);
    }

    // Without the case or a dropped apostrophe a letter and its mark may make one letter: the form is made again.
    private static String composed(StringBuilder word) {
        return Normalizer.normalize(word, Normalizer.Form.NFKC);
    }

    // A character is judged by its NFKC form, as the text is compared in it: a full-width letter is a letter.
    private static Kind kindOf(String text, int start, int end) {
        String form = Normalizer.normalize(text.substring(start, end), Normalizer.Form.NFKC);
        if (form.codePoints().anyMatch(Character::isLetterOrDigit)) {
            return Kind.WORD;
        }
        if (form.codePoints().anyMatch(PhraseMatcher::isMark)) {
            return Kind.MARK;
        }
        if (form.codePoints().allMatch(character -> Character.getType(character) == Character.FORMAT)) {
            return Kind.UNSEEN;
        }
        if (form.length() == 1) {
            int character = form.charAt(0);
            if (character == PLUS) {
                return Kind.PLUS;
            }
            if (character == APOSTROPHE || character == TYPOGRAPHIC_APOSTROPHE) {
                return Kind.APOSTROPHE;
            }
        }
        return Kind.SEPARATOR;
    }

    private static boolean isMark(int character) {
        int type = Character.getType(character);
        return type == Character.NON_SPACING_MARK
                || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    /** A phrase found in a text and its place there: the first character and the one after the last. */
    public record Match(String phrase, int start, int end) {}

    /** A word in the common form with the place of its own characters in the text. */
    private record Word(String text, int start, int end) {}

    /** A phrase that stands in a text, by the number of its first word there. */
    private record Place(int first, List<String> words) {}

    /** What a character is when a text is cut into words. */
    private enum Kind {
        WORD,
        // A mark and an apostrophe go on a word but do not open one.
        MARK,
        APOSTROPHE,
        // A character without a width, as a soft hyphen, does not cut the word it stands in.
        UNSEEN,
        PLUS,
        SEPARATOR
    }
}
