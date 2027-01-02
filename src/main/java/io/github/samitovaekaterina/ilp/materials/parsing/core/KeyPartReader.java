package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Takes the answers under the name of one exercise apart by their numbers. */
final class KeyPartReader {

    // A hyphen after the first number of a range, as in 1-9 or 1.-9.
    private static final Pattern RANGE = Pattern.compile("[" + LineText.DASHES + "]\\s?(\\d{1,3}).*");

    // What stands before the second number of a range, as 1 - before 2. or 1.- before 2.
    private static final Pattern START_OF_A_RANGE =
            Pattern.compile("^(?:\\S* )?\\(?(\\d{1,3})([.)]*)\\s?[" + LineText.DASHES + "]");

    private static final Pattern NUMBER = Pattern.compile("\\d{1,3}");

    private final Paragraphs paragraphs;
    private final List<Word> words = new ArrayList<>();
    // The words that are the number of an answer.
    private final BitSet numbers = new BitSet();
    private final List<ExerciseAnswer> answers = new ArrayList<>();
    private final List<String> unread = new ArrayList<>();
    private boolean oneUnderAnother;
    // The place after the last word of the list of answers.
    private int endOfAll;

    private KeyPartReader(Paragraphs paragraphs, List<PageLine> lines, boolean underATitle) {
        this.paragraphs = paragraphs;
        // The answer on the line of a title is set like the title, and a number may be larger than its answer.
        List<PageLine> measured = lines.subList(underATitle ? 1 : 0, lines.size());
        float size = measured.stream()
                .filter(KeyPartReader::startsWithANumber)
                .findFirst()
                .or(() -> measured.stream().findFirst())
                .map(line -> line.line().words())
                .map(all -> LineText.sizeOf(new PdfLine(all.subList(all.size() > 1 ? 1 : 0, all.size()))))
                .orElse(0f);
        for (PageLine line : lines) {
            // A line set smaller than the first answer is a note about the source, unless it starts with a number.
            if (LineText.sizeOf(line.line()) >= size - LineText.SAME_SIZE) {
                IntStream.range(0, line.line().words().size()).forEach(word -> words.add(new Word(line, word)));
            } else if (startsWithANumber(line)) {
                unread.add(line.line().text());
            }
        }
    }

    static KeyPart read(
            String number, String title, int page, List<PageLine> lines, boolean underATitle, Paragraphs paragraphs) {
        KeyPartReader reader = new KeyPartReader(paragraphs, lines, underATitle);
        reader.read();
        // A title with a number may be the answers themselves, as in Exercise 1 - 1. a 2. b.
        if (KeySection.holdsAnswers(title)) {
            reader.unread.addFirst(title);
        }
        return new KeyPart(number, title, page, AnswerKind.UNKNOWN, reader.answers, reader.unread);
    }

    private void read() {
        markTheNumbers();
        endOfAll = startOfAnotherList();
        List<Integer> all = numbers.get(0, endOfAll).stream().boxed().toList();
        List<Integer> atTheStart =
                all.stream().filter(word -> words.get(word).at() == 0).toList();
        // When most of the numbers start a line, a number inside a line may be a word of an answer.
        boolean goOnByOne = IntStream.range(0, all.size()).allMatch(next -> numberAt(all.get(next)) == next + 1);
        oneUnderAnother = !goOnByOne && atTheStart.size() * 2 > all.size();
        take(theNextOnes(oneUnderAnother ? atTheStart : all));
        leaveUnread(endOfAll, words.size());
    }

    // The order matters: whether a number starts a range depends on the number before it.
    private void markTheNumbers() {
        int last = 0;
        for (int word = 0; word < words.size(); word++) {
            if (isANumberWithAText(word) && !isTheEndOfARange(word, last)) {
                numbers.set(word);
                last = numberAt(word);
            }
        }
    }

    private void leaveUnread(int from, int to) {
        if (from < to) {
            unread.add(textOf(from, to));
        }
    }

    // The numbers that start again from one are those of something else.
    private int startOfAnotherList() {
        return numbers.stream()
                .filter(word -> numberAt(word) == 1)
                .skip(1)
                .findFirst()
                .orElse(words.size());
    }

    // A number without a text after it is a word of the answer before it.
    private boolean isANumberWithAText(int at) {
        String word = words.get(at).text();
        boolean alone = ItemSigns.numberAlone(word) > 0;
        boolean followed =
                at + 1 < words.size() && ItemSigns.numberOf(words.get(at + 1).text()) == 0;
        return ItemSigns.numberOf(word) > 0 && (!alone || followed);
    }

    // As the second number in 1. - 2. or in 1- 2. on one line; a 1 in the text of an answer after 1. starts no range.
    private boolean isTheEndOfARange(int at, int last) {
        int start = Math.max(at - 2, at - words.get(at).at());
        Matcher before = START_OF_A_RANGE.matcher(textOf(start, at));
        if (!before.matches()) {
            return false;
        }
        int first = Integer.parseInt(before.group(1));
        boolean hasASign = !before.group(2).isEmpty();
        return first < numberAt(at) && (first > last || hasASign);
    }

    private static boolean isARange(int number, String text) {
        Matcher range = RANGE.matcher(text);
        return range.matches() && Integer.parseInt(range.group(1)) > number;
    }

    private int numberAt(int word) {
        return ItemSigns.numberOf(words.get(word).text());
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
        // The end of the list stands after the last answer.
        List<Integer> places = new ArrayList<>(starts);
        places.add(endOfAll);
        leaveUnread(0, places.getFirst());
        boolean severalParagraphs = isMostInParagraphs(places);
        for (int next = 1; next < places.size(); next++) {
            int start = places.get(next - 1);
            int until = places.get(next);
            int whole = withoutTheSignsOfTheNext(until);
            int end = severalParagraphs ? whole : endOfTheParagraph(start, whole);
            String text = ItemSigns.afterTheNumber(textOf(start, end));
            // Only the last answer may have a text of something else after it.
            if ((end == whole || until == endOfAll) && isSure(start, end, until, text)) {
                answers.add(new ExerciseAnswer(numberAt(start), text, linesOf(start, end)));
            } else {
                unread.add(textOf(start, end));
            }
            leaveUnread(end, until);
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

    private boolean isMostInParagraphs(List<Integer> places) {
        int several = 0;
        for (int next = 1; next < places.size(); next++) {
            int end = withoutTheSignsOfTheNext(places.get(next));
            several += endOfTheParagraph(places.get(next - 1), end) < end ? 1 : 0;
        }
        return several > 1 && several * 2 > places.size() - 1;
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

    private boolean isSure(int start, int end, int until, String text) {
        int number = numberAt(start);
        int after = until == endOfAll ? 0 : numberAt(until);
        // The other list starts on the line of this answer.
        boolean isCut =
                until == endOfAll && until < words.size() && words.get(until).at() > 0;
        // In a row of numbers over a row of answers the number before stands right before this one.
        boolean inARow = start > 0
                && number > 1
                && ItemSigns.numberAlone(words.get(start - 1).text()) == number - 1;
        boolean holdsAnotherNumber = !numbers.get(start + 1, until).isEmpty();
        return !text.isEmpty()
                && !isCut
                && !inARow
                && !holdsAnotherNumber
                && !isARange(number, text)
                && (after == number + 1 || mayHaveNoNext(start, end, after, text));
    }

    // A lost number leaves its answer in the one before, unless that one takes a line of its own.
    private boolean mayHaveNoNext(int start, int end, int after, String text) {
        int number = numberAt(start);
        boolean aLostOne = NUMBER.matcher(text)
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
                int first = words.get(start).at();
                lines.add(new Piece(words.get(start).line(), first, first + word - start).asALine());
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
