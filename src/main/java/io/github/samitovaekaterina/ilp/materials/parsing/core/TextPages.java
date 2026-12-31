package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.materials.pdf.PdfDocument;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Gives the text of the pages without their running lines, such as a running title or a page number. */
final class TextPages {

    // A running line is printed on two pages at heights that differ by less than this, in points.
    private static final float SAME_HEIGHT = 1f;

    // The digits of any script and a dot between two of them, so that the number of a section goes whole.
    private static final Pattern NUMBER = Pattern.compile("\\p{Nd}+(?:\\.(?=\\p{Nd}))?");

    // A line that is nothing but a number short enough to be the number of a page.
    private static final Pattern ONLY_A_NUMBER = Pattern.compile("\\p{Nd}{1,9}");

    // So far from every number of a page that the difference to it never equals the distance between two pages.
    private static final int NOT_A_NUMBER = Integer.MIN_VALUE;

    private TextPages() {}

    /**
     * Takes the running lines away from every page. A running line is the first or the last line of a page. Another
     * page has the same line at an end, at the same height. On one of these pages it is set smaller than the main text.
     * A line that is only a number, of any size, counts too when the number grows with the pages. A line that no other
     * page has always stays.
     */
    static List<TextPage> of(PdfDocument document) {
        List<List<PdfLine>> lines = document.pages().stream()
                .map(page -> page.lines().stream()
                        .filter(line -> !line.words().isEmpty())
                        .toList())
                .toList();
        List<List<End>> ends = new ArrayList<>();
        for (int page = 0; page < lines.size(); page++) {
            ends.add(endsOf(lines.get(page), page));
        }
        Map<String, List<End>> endsOfTheWords =
                ends.stream().flatMap(List::stream).collect(Collectors.groupingBy(End::words));
        List<Float> mainSizes = new ArrayList<>();
        float mainSizeBefore = 0;
        for (int page = 0; page < lines.size(); page++) {
            float mainSize = mainSizeOf(lines.get(page), ends.get(page), endsOfTheWords, mainSizeBefore);
            mainSizes.add(mainSize);
            mainSizeBefore = lines.get(page).isEmpty() ? mainSizeBefore : mainSize;
        }
        List<TextPage> text = new ArrayList<>();
        for (int page = 0; page < lines.size(); page++) {
            List<PdfLine> left = new ArrayList<>(lines.get(page));
            for (End end : ends.get(page)) {
                if (isRunning(end, endsOfTheWords, mainSizes)) {
                    left.remove(end.isFirst() ? 0 : left.size() - 1);
                }
            }
            text.add(new TextPage(document.pages().get(page).number(), mainSizes.get(page), left));
        }
        return text;
    }

    private static boolean isRunning(End end, Map<String, List<End>> endsOfTheWords, List<Float> mainSizes) {
        return anotherPageHas(
                end,
                endsOfTheWords,
                other -> end.isSmallerThan(mainSizes)
                        || other.isSmallerThan(mainSizes)
                        || (long) other.number() - end.number() == other.page() - end.page());
    }

    // Only the ends with the same words are looked at: the words are looked up, not compared with every other end.
    private static boolean anotherPageHas(End end, Map<String, List<End>> endsOfTheWords, Predicate<End> suchAnEnd) {
        return endsOfTheWords.get(end.words()).stream()
                .anyMatch(other -> other.page() != end.page()
                        && Math.abs(other.top() - end.top()) < SAME_HEIGHT
                        && suchAnEnd.test(other));
    }

    // A page with one line has one end, and the line is the first one.
    private static List<End> endsOf(List<PdfLine> lines, int page) {
        List<End> ends = new ArrayList<>();
        if (!lines.isEmpty()) {
            ends.add(endOf(lines.getFirst(), page, true));
        }
        if (lines.size() > 1) {
            ends.add(endOf(lines.getLast(), page, false));
        }
        return ends;
    }

    private static End endOf(PdfLine line, int page, boolean isFirst) {
        String text = line.text();
        int number = ONLY_A_NUMBER.matcher(text).matches()
                ? text.codePoints().reduce(0, (sum, digit) -> sum * 10 + Character.digit(digit, 10))
                : NOT_A_NUMBER;
        String words = NUMBER.matcher(text).replaceAll("");
        return new End(page, isFirst, words, line.place().top(), sizeOf(line), number);
    }

    // An end that other pages have too has no say; on a tie the size of the page before wins, then the largest.
    private static float mainSizeOf(
            List<PdfLine> lines, List<End> ends, Map<String, List<End>> endsOfTheWords, float mainSizeBefore) {
        List<PdfLine> counted = new ArrayList<>(lines);
        for (End end : ends) {
            if (anotherPageHas(end, endsOfTheWords, other -> true)) {
                counted.remove(end.isFirst() ? 0 : counted.size() - 1);
            }
        }
        Map<Float, Integer> linesOfTheSize = new HashMap<>();
        for (PdfLine line : counted.isEmpty() ? lines : counted) {
            linesOfTheSize.merge(sizeOf(line), 1, Integer::sum);
        }
        int most = linesOfTheSize.values().stream().max(Integer::compare).orElse(0);
        List<Float> mostFrequent = linesOfTheSize.keySet().stream()
                .filter(size -> linesOfTheSize.get(size) == most)
                .toList();
        return mostFrequent.contains(mainSizeBefore)
                ? mainSizeBefore
                : mostFrequent.stream().max(Float::compare).orElse(0f);
    }

    private static float sizeOf(PdfLine line) {
        return line.words().stream()
                .map(word -> word.font().size())
                .max(Float::compare)
                .orElseThrow();
    }

    /** The first or the last line of a page as the other pages see it. */
    private record End(int page, boolean isFirst, String words, float top, float size, int number) {

        boolean isSmallerThan(List<Float> mainSizes) {
            return size < mainSizes.get(page);
        }
    }
}
