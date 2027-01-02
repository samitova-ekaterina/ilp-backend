package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.stream.Stream;

/** Reads the number or the letter that an item, an option or an answer starts with. */
final class ItemSigns {

    private ItemSigns() {}

    // Where the digits end that start at a place of the text.
    static int digitsFrom(int start, String text) {
        int end = start;
        while (end < text.length() && Character.isDigit(text.charAt(end))) {
            end++;
        }
        return end;
    }

    // The number of an item starts a text: up to three digits, then a dot or a bracket; zero when none.
    static int numberOf(String text) {
        int digits = digitsFrom(0, text);
        boolean closed = digits >= 1 && digits <= 3 && isAClosingSign(text, digits);
        boolean partOfANumber = digits + 1 < text.length() && Character.isDigit(text.charAt(digits + 1));
        return closed && !partOfANumber ? Integer.parseInt(text.substring(0, digits)) : 0;
    }

    static boolean standInside(String text) {
        return Stream.of(text.split(" ")).anyMatch(word -> numberOf(word) > 0);
    }

    // The text of an item without its number and the signs after it: a dot, a bracket or both.
    static String afterTheNumber(String text) {
        int sign = digitsFrom(0, text);
        boolean both = text.startsWith(".)", sign) || text.startsWith(").", sign);
        return text.substring(sign + (both ? 2 : 1)).strip();
    }

    // The place in the alphabet of a letter that starts a text as the sign of an item; zero when none.
    static int letterOf(String text) {
        boolean sign = text.length() >= 2
                && isAnEnglishLetter(text.charAt(0))
                && isAClosingSign(text, 1)
                && (text.length() == 2 || Character.isWhitespace(text.charAt(2)));
        return sign ? Character.toLowerCase(text.charAt(0)) - 'a' + 1 : 0;
    }

    // A word that is a number with its sign and nothing else; zero when it is not.
    static int numberAlone(String word) {
        return numberOf(word) > 0 && afterTheNumber(word).isEmpty() ? numberOf(word) : 0;
    }

    static boolean isAnEnglishLetter(char sign) {
        return (sign >= 'a' && sign <= 'z') || (sign >= 'A' && sign <= 'Z');
    }

    private static boolean isAClosingSign(String text, int at) {
        return at < text.length() && (text.charAt(at) == '.' || text.charAt(at) == ')');
    }
}
