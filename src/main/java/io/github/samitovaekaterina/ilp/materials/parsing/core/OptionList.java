package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.IntStream;

/** A list of options with letters and the lines around it. */
final class OptionList {

    private final Paragraphs paragraphs;
    private final SortedMap<Integer, StringBuilder> options = new TreeMap<>();
    private final List<Piece> before = new ArrayList<>();
    // All that was read since the list started, and a part of it: the lines that are not in the list.
    private final List<Piece> sinceTheStart = new ArrayList<>();
    private final List<Piece> after = new ArrayList<>();
    private final List<PageLine> lines = new ArrayList<>();
    private String firstLetter = "";
    private boolean startsInsideALine;
    private boolean hasALetterTwice;
    private StringBuilder lastOption;
    private Piece lastLine;
    private boolean isIndented;

    private OptionList(Paragraphs paragraphs) {
        this.paragraphs = paragraphs;
    }

    static OptionList none(List<Piece> pieces) {
        OptionList list = new OptionList(null);
        list.before.addAll(pieces);
        return list;
    }

    // A list has two options or more: their letters go from the first one without a break, and each has a text.
    static OptionList in(List<Piece> pieces, Paragraphs paragraphs) {
        OptionList list = new OptionList(paragraphs);
        pieces.forEach(list::read);
        boolean whole = list.options.size() > 1
                && list.options.lastKey() == list.options.size()
                && list.options.values().stream().noneMatch(StringBuilder::isEmpty);
        if (whole) {
            return list;
        }
        if (!list.startsInsideALine) {
            return none(pieces);
        }
        // A cell with a letter is not a part of the text before it, as in two columns to match.
        OptionList rest = none(list.before);
        rest.after.addAll(list.sinceTheStart);
        return rest;
    }

    List<String> texts() {
        return options.values().stream().map(StringBuilder::toString).toList();
    }

    List<Piece> before() {
        return before;
    }

    List<Piece> after() {
        return after;
    }

    List<PageLine> lines() {
        return lines;
    }

    // The letters start again, so these are lists of different items.
    boolean isOfSeveralLists() {
        return hasALetterTwice;
    }

    private void read(Piece piece) {
        List<Integer> signs = signsIn(piece);
        if (!signs.isEmpty()) {
            takeOptions(piece, signs);
        } else if (options.isEmpty()) {
            before.add(piece);
        } else if (lastLine != null && paragraphs.goesOn(lastLine.asALine(), piece.line(), isIndented)) {
            LineText.append(lastOption, piece.text());
            lines.add(piece.line());
            sinceTheStart.add(piece);
            lastLine = piece;
            isIndented = false;
        } else {
            sinceTheStart.add(piece);
            after.add(piece);
            lastLine = null;
        }
    }

    private void takeOptions(Piece piece, List<Integer> signs) {
        int first = signs.getFirst();
        if (isTheFirstLetterAgain(letterAt(piece, first))) {
            // The line before was a title with a letter of its own.
            before.addAll(sinceTheStart);
            sinceTheStart.clear();
            after.clear();
            lines.clear();
            options.clear();
        }
        if (first > 0) {
            (options.isEmpty() ? before : after).add(piece.cut(0, first));
        }
        startsInsideALine = options.isEmpty() ? first > 0 : startsInsideALine;
        lines.add(piece.line());
        sinceTheStart.add(piece.cut(first, piece.words().size()));
        for (int sign = 0; sign < signs.size(); sign++) {
            int start = signs.get(sign);
            int end = sign + 1 < signs.size()
                    ? signs.get(sign + 1)
                    : piece.words().size();
            Piece text = piece.cut(start + 1, end);
            lastOption = new StringBuilder(text.text());
            lastLine = text.words().isEmpty() ? null : text;
            options.put(letterAt(piece, start), lastOption);
        }
        // The next line may start under the letter, but not when other options stand before the last one.
        isIndented = signs.size() == 1;
    }

    // The places of the words that are letters of options.
    private List<Integer> signsIn(Piece piece) {
        List<Integer> signs = new ArrayList<>();
        int previous = 0;
        for (int word = 0; word < piece.words().size(); word++) {
            int letter = letterAt(piece, word);
            boolean atTheStart = word == 0 || piece.startsACell(word);
            if (isTaken(letter, previous, word == 0, atTheStart)) {
                // The first letter of the list says whether its letters are small or capital.
                firstLetter = signs.isEmpty() && (options.isEmpty() || letter == 1)
                        ? piece.words().get(word).text()
                        : firstLetter;
                signs.add(word);
                previous = letter;
            } else if (atTheStart && options.containsKey(letter)) {
                hasALetterTwice = true;
            }
        }
        return signs;
    }

    // A line starts with the next letter, a cell with any new one; inside a cell stands the one after the last.
    private boolean isTaken(int letter, int previous, boolean startsTheLine, boolean startsACell) {
        boolean isNew = letter > previous && !options.containsKey(letter);
        boolean isAgain = previous == 0 && isTheFirstLetterAgain(letter);
        if (startsTheLine) {
            return letter == firstMissingLetter() || isAgain;
        }
        return startsACell ? isNew || isAgain : isNew && previous > 0 && letter == previous + 1;
    }

    private int letterAt(Piece piece, int word) {
        String text = piece.words().get(word).text();
        int letter = ItemSigns.letterOf(text);
        if (letter == 0 || firstLetter.isEmpty() || isTheFirstLetterAgain(letter)) {
            return letter;
        }
        return areOfOneList(text, firstLetter) ? letter : 0;
    }

    // The letters of one list are all small or all capital.
    static boolean areOfOneList(String text, String other) {
        return Character.isUpperCase(text.charAt(0)) == Character.isUpperCase(other.charAt(0));
    }

    private boolean isTheFirstLetterAgain(int letter) {
        return letter == 1 && options.size() == 1 && options.containsKey(1);
    }

    private int firstMissingLetter() {
        IntStream letters = IntStream.rangeClosed(1, options.size() + 1);
        return letters.filter(letter -> !options.containsKey(letter)).min().orElseThrow();
    }
}
