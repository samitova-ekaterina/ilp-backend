package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfWord;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Takes the answers under the name of one exercise apart by their numbers. */
final class KeyPartReader {

    // A hyphen after the first number of a range, as in 1-9 or 1.-9.
    private static final Pattern RANGE = Pattern.compile("[" + LineText.DASHES + "]\\s?\\d.*");

    private static final Pattern NUMBER = Pattern.compile("\\d{1,3}");

    private final Paragraphs paragraphs;
    private final List<Word> words = new ArrayList<>();
    private final List<ExerciseAnswer> answers = new ArrayList<>();
    private final List<String> unread = new ArrayList<>();
    private boolean oneUnderAnother;
    // The place after the last word of the list of answers.
    private int endOfAll;

    private KeyPartReader(Paragraphs paragraphs, List<PageLine> lines) {
        this.paragraphs = paragraphs;
        float size = lines.stream()
                .filter(KeyPartReader::startsWithANumber)
                .findFirst()
                .or(() -> lines.stream().findFirst())
                .map(line -> LineText.sizeOf(line.line()))
                .orElse(0f);
        for (PageLine line : lines) {
            // A line set smaller than the first answer is a note about the source, unless it starts with a number.
            if (LineText.sizeOf(line.line()) < size - LineText.SAME_SIZE) {
                if (startsWithANumber(line)) {
                    unread.add(line.line().text());
                }
                continue;
            }
            for (int word = 0; word < line.line().words().size(); word++) {
                words.add(new Word(line, word));
            }
        }
    }

    static KeyPart read(String number, String title, int page, List<PageLine> lines, Paragraphs paragraphs) {
        KeyPartReader reader = new KeyPartReader(paragraphs, lines);
        reader.read();
        // A title with a number may be the answers themselves, as in Exercise 1 - 1. a 2. b.
        if (ItemSigns.standInside(title)) {
            reader.unread.addFirst(title);
        }
        return new KeyPart(number, title, page, AnswerKind.UNKNOWN, reader.answers, reader.unread);
    }

    private void read() {
        endOfAll = startOfAnotherList();
        List<Integer> all = new ArrayList<>();
        for (int word = 0; word < endOfAll; word++) {
            if (isANumber(word)) {
                all.add(word);
            }
        }
        List<Integer> atTheStart =
                all.stream().filter(word -> words.get(word).at() == 0).toList();
        // When most of the numbers start a line, a number inside a line may be a word of an answer.
        oneUnderAnother = !goOnByOne(all) && atTheStart.size() * 2 > all.size();
        take(theNextOnes(oneUnderAnother ? atTheStart : all));
        if (endOfAll < words.size()) {
            unread.add(textOf(endOfAll, words.size()));
        }
    }

    // The numbers that start again from one are those of something else.
    private int startOfAnotherList() {
        boolean started = false;
        for (int word = 0; word < words.size(); word++) {
            boolean one = isANumber(word) && numberAt(word) == 1;
            if (one && started) {
                return word;
            }
            started = started || one;
        }
        return words.size();
    }

    // A number without a text after it is a word of the answer before it.
    private boolean isANumber(int at) {
        String word = words.get(at).text();
        boolean alone = ItemSigns.numberAlone(word) > 0;
        boolean followed =
                at + 1 < words.size() && ItemSigns.numberOf(words.get(at + 1).text()) == 0;
        return ItemSigns.numberOf(word) > 0 && (!alone || followed) && !isTheEndOfARange(at);
    }

    // As the second number in 1. - 2. or in 1.- 2. on one line.
    private boolean isTheEndOfARange(int at) {
        int start = at > 0 && numberAt(at - 1) > 0 ? at - 1 : at - 2;
        if (at - start > words.get(at).at() || numberAt(start) == 0) {
            return false;
        }
        String between = ItemSigns.afterTheNumber(textOf(start, at));
        return between.length() == 1 && LineText.startsWithADash(between);
    }

    private int numberAt(int word) {
        return ItemSigns.numberOf(words.get(word).text());
    }

    private boolean goOnByOne(List<Integer> numbers) {
        for (int next = 0; next < numbers.size(); next++) {
            if (numberAt(numbers.get(next)) != next + 1) {
                return false;
            }
        }
        return true;
    }

    private List<Integer> theNextOnes(List<Integer> numbers) {
        Map<Integer, Long> ahead =
                numbers.stream().collect(Collectors.groupingBy(this::numberAt, Collectors.counting()));
        List<Integer> taken = new ArrayList<>();
        int last = 0;
        for (int word : numbers) {
            int number = numberAt(word);
            // The next number, or the nearest larger one when the key lost it.
            boolean isLost = ahead.getOrDefault(last + 1, 0L) == 0;
            ahead.merge(number, -1L, Long::sum);
            if (isLost ? number > last : number == last + 1) {
                taken.add(word);
                last = number;
            }
        }
        return taken;
    }

    private void take(List<Integer> starts) {
        int first = starts.isEmpty() ? endOfAll : starts.getFirst();
        if (first > 0) {
            unread.add(textOf(0, first));
        }
        boolean severalParagraphs = isMostInParagraphs(starts);
        for (int next = 0; next < starts.size(); next++) {
            int start = starts.get(next);
            int until = next + 1 == starts.size() ? endOfAll : starts.get(next + 1);
            int whole = withoutTheSignsOfTheNext(until);
            int end = severalParagraphs ? whole : endOfTheParagraph(start, whole);
            // Only the last answer may have a text of something else after it.
            if ((end == whole || until == endOfAll) && isSure(start, end, until)) {
                answers.add(new ExerciseAnswer(
                        numberAt(start), ItemSigns.afterTheNumber(textOf(start, end)), linesOf(start, end)));
            } else {
                unread.add(textOf(start, end));
            }
            if (end < until) {
                unread.add(textOf(end, until));
            }
        }
    }

    // A tick or a star that starts the line of the next number is not a word of the answer.
    private int withoutTheSignsOfTheNext(int until) {
        int end = until;
        while (end < words.size()
                && words.get(end).at() > 0
                && words.get(end - 1).text().chars().noneMatch(Character::isLetterOrDigit)) {
            end--;
        }
        return end < words.size() && words.get(end).at() == 0 ? end : until;
    }

    private boolean isMostInParagraphs(List<Integer> starts) {
        int several = 0;
        for (int next = 0; next < starts.size(); next++) {
            int until = next + 1 == starts.size() ? endOfAll : starts.get(next + 1);
            several += endOfTheParagraph(starts.get(next), until) < until ? 1 : 0;
        }
        return several > 1 && several * 2 > starts.size();
    }

    // An answer goes on to the next line when the next word had no room on this one.
    private int endOfTheParagraph(int start, int end) {
        for (int word = start + 1; word < end; word++) {
            if (words.get(word).at() == 0
                    && !paragraphs.hadNoRoom(
                            words.get(word - 1).line(), words.get(word).line())) {
                return word;
            }
        }
        return end;
    }

    private boolean holdsAnotherNumber(int start, int until) {
        return IntStream.range(start + 1, until).anyMatch(this::isANumber);
    }

    private boolean isSure(int start, int end, int until) {
        int number = numberAt(start);
        int after = until == endOfAll ? 0 : numberAt(until);
        String text = ItemSigns.afterTheNumber(textOf(start, end));
        // The other list starts on the line of this answer.
        boolean isCut =
                until == endOfAll && until < words.size() && words.get(until).at() > 0;
        // In a row of numbers over a row of answers the number before stands right before this one.
        boolean inARow = start > 0
                && number > 1
                && ItemSigns.numberAlone(words.get(start - 1).text()) == number - 1;
        return !text.isEmpty()
                && !isCut
                && !inARow
                && !holdsAnotherNumber(start, until)
                && !RANGE.matcher(text).matches()
                && (after == number + 1 || mayHaveNoNext(start, end, after));
    }

    // A lost number leaves its answer in the one before, unless that one takes a line of its own.
    private boolean mayHaveNoNext(int start, int end, int after) {
        int number = numberAt(start);
        boolean aLostOne = NUMBER.matcher(ItemSigns.afterTheNumber(textOf(start, end)))
                .results()
                .map(found -> Integer.parseInt(found.group()))
                .anyMatch(found -> after == 0 ? found == number + 1 : found > number && found < after);
        boolean onItsOwnLine = oneUnderAnother && linesOf(start, end).size() == 1;
        return !aLostOne && (after == 0 || onItsOwnLine);
    }

    private String textOf(int from, int to) {
        StringBuilder text = new StringBuilder();
        for (int word = from; word < to; word++) {
            if (words.get(word).at() == 0) {
                LineText.append(text, words.get(word).text());
            } else {
                text.append(word == from ? "" : " ").append(words.get(word).text());
            }
        }
        return text.toString();
    }

    // The words of an answer by the lines they stand on.
    private List<PageLine> linesOf(int from, int to) {
        List<PageLine> lines = new ArrayList<>();
        int start = from;
        for (int word = from + 1; word <= to; word++) {
            if (word == to || words.get(word).at() == 0) {
                PageLine line = words.get(start).line();
                List<PdfWord> ofTheLine = line.line().words();
                int first = words.get(start).at();
                lines.add(new PageLine(line.page(), new PdfLine(ofTheLine.subList(first, first + word - start))));
                start = word;
            }
        }
        return lines;
    }

    private static boolean startsWithANumber(PageLine line) {
        return ItemSigns.numberOf(line.line().text()) > 0;
    }

    /** A word of the answers by its place in a line. */
    private record Word(PageLine line, int at) {

        private String text() {
            return line.line().words().get(at).text();
        }
    }
}
