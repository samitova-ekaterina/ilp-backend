package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.common.text.PhraseMatcher;
import io.github.samitovaekaterina.ilp.materials.parsing.core.ExerciseBlocks.Row;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfWord;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/** Divides an answer section into the parts that are named by exercises. */
final class KeySection {

    // As 1. red, 1-3. red, 1 - 3 red or (1) red, but not as the number of a page; after other words only with a text.
    private static final Pattern NUMBERED = Pattern.compile("^\\(?\\d+([^\\d\\s\\p{L}]|\\s[" + LineText.DASHES
            + "]\\s*\\d)|\\s\\(?\\d+([" + LineText.DASHES + ".)]\\S*\\s|[.)]\\p{Ll})");
    // The first answer on the line of a name or a title stands right after it, after another number or after a sign.
    private static final Pattern FIRST_ANSWER =
            Pattern.compile("(^|[:)]|\\d\\s|\\d[,.)]\\s(?=1[.)]))[^\\p{L}\\d:)]*(?=\\d+([.)](\\s+\\S|[^\\s\\d])|\\s?["
                    + LineText.DASHES + "]\\s*(?!\\d+\\W*$)\\S)|(a|(?<!\\p{Pd}\\s)A)[.)]\\s)");
    // The first two answers after a word, as in Verbs 1. Time: noon 2. green.
    private static final Pattern FIRST_TWO = Pattern.compile("\\s(?=1[.)]\\D(?:(?!\\s[12][.)]).)*+\\s2[.)])");
    // A range without a sign after its numbers, as 60-62 or 1 - 2.
    private static final Pattern RANGE =
            Pattern.compile("^(\\d++)\\s?[" + LineText.DASHES + "]\\s?(\\d{1,3}+)(?![.)])");
    private static final Pattern NUMBER_WITH_A_SIGN = Pattern.compile("(?<!\\d)\\d{1,3}(?=[.)](?!\\d))");
    // The number of an answer right after another number, as 2 in page 3, 2. are.
    private static final Pattern NUMBER_AFTER_A_PAGE = Pattern.compile("(?<=\\d[,.)]\\s)\\d{1,3}(?=[.)]\\s*\\p{Ll})");
    // The number of the next answer after a word, as 3 in green 3. blue and in green, 3-4 blue.
    private static final Pattern NEXT_ANSWER = Pattern.compile("(?<=\\p{L}[^\\p{L}\\d\\s]{0,2}\\s)\\d{1,3}(?=\\s?["
            + LineText.DASHES + "]\\s?\\d|[.)](?!\\d)\\s*\\p{P}?[^\\s\\p{P}])");
    private static final Pattern ENDS_WITH_A_NUMBER = Pattern.compile("\\d[.)]$");
    private static final Pattern MORE_PARTS = Pattern.compile("([" + LineText.DASHES + ".]\\d+)*+");
    private static final Pattern BEFORE_THE_NUMBER = Pattern.compile("[^\\p{L}\\p{Nd}:]*");
    private static final String SIGNS = "([\\p{P}&&[^(:]]*(\\s+|$|(?=\\()))?";
    // The signs after the number of a name, and the number of a page in brackets, as in 1. (page 3).
    private static final Pattern AFTER_THE_NAME = Pattern.compile(SIGNS + "(\\((?!1\\))[^()]*\\)" + SIGNS + ")?");

    private final ExerciseMarking marking;
    private final PhraseMatcher words;
    private final Paragraphs paragraphs;
    private final List<KeyPart> parts = new ArrayList<>();
    private Name name = Name.NONE;
    private List<PageLine> lines = new ArrayList<>();

    private KeySection(ExerciseMarking marking, Paragraphs paragraphs) {
        this.paragraphs = paragraphs;
        this.marking = marking;
        this.words = new PhraseMatcher(marking.words());
    }

    // Lines before the first name and after a title stand under no name; they make a part when they hold answers.
    static List<KeyPart> partsOf(
            List<Row> rows,
            BitSet titles,
            ExerciseMarking marking,
            PhraseMatcher wordsOfAnswers,
            Paragraphs paragraphs) {
        KeySection section = new KeySection(marking, paragraphs);
        for (int at = 0; at < rows.size(); at++) {
            Row row = rows.get(at);
            String nextLine = at + 1 < rows.size() ? rows.get(at + 1).text() : "";
            Optional<Name> next = section.nameIn(row, nextLine);
            boolean title = next.isEmpty() && titles.get(at);
            // The answers may follow the title on its line.
            Optional<PageLine> answers =
                    title ? lineFrom(row, firstAnswerAfter(wordsOfAnswers, row.text())) : next.flatMap(Name::answers);
            // The title may be printed again in the middle of a part, as at the top of the next page.
            if (title && answers.isEmpty() && !row.look().larger() && section.goesOnWith(nextLine)) {
                continue;
            }
            if (next.isPresent() || title || row.look().larger()) {
                section.close();
                section.name = next.orElse(new Name("", "", "", 0, answers));
                answers.ifPresent(section.lines::add);
            } else {
                section.lines.add(row.inThePage());
            }
        }
        section.close();
        return section.parts;
    }

    private boolean goesOnWith(String nextLine) {
        boolean anotherList =
                ItemSigns.numberOf(nextLine) < 2 && (holdsAnswers(nextLine) || ItemSigns.letterOf(nextLine) == 1);
        return lines.isEmpty() ? !name.number().isEmpty() : !anotherList;
    }

    // Where the first answer stands after the words of a title; the end of the text when none does.
    static int firstAnswerAfter(PhraseMatcher words, String title) {
        return first(FIRST_ANSWER, title, words.findIn(title).getFirst().end());
    }

    // A range alone, as 60-62, is that of the pages a title sends to, but where a range from one may be of answers.
    static boolean isAnswered(PhraseMatcher words, String title, boolean mayStartFromOne) {
        String answers = title.substring(firstAnswerAfter(words, title));
        Matcher range = RANGE.matcher(answers);
        if (answers.isEmpty() || !range.lookingAt()) {
            return !answers.isEmpty();
        }
        // The next number after the range says that it is one of answers, as in 1 - 2 green 3. blue.
        int next = Integer.parseInt(range.group(2)) + 1;
        return (mayStartFromOne && range.group(1).equals("1"))
                || numbersIn(NEXT_ANSWER, answers.substring(range.end())).anyMatch(number -> number == next);
    }

    private static IntStream numbersIn(Pattern pattern, String text) {
        return pattern.matcher(text).results().mapToInt(found -> Integer.parseInt(found.group()));
    }

    private static int first(Pattern pattern, String text, int from) {
        Matcher found = pattern.matcher(text).region(from, text.length());
        return found.find() ? found.end() : text.length();
    }

    static boolean holdsAnswers(String text) {
        return NUMBERED.matcher(text).find();
    }

    private void close() {
        String title = name.title();
        boolean named = !name.number().isEmpty();
        // The text after the colon is a title when the answers start on the next line.
        if (named
                && name.answers().isPresent()
                && lines.size() > 1
                && !holdsAnswers(lines.getFirst().line().text())
                && ItemSigns.numberOf(lines.get(1).line().text()) == 1) {
            title = lines.removeFirst().line().text();
        }
        if (named || !lines.isEmpty()) {
            int page = named ? name.page() : lines.getFirst().page();
            KeyPart part = KeyPartReader.read(
                    name.number(), title, page, lines, !named && name.answers().isPresent(), paragraphs);
            part = name.unit().isEmpty() ? part : part.withUnread(name.unit());
            boolean unread =
                    part.unread().stream().anyMatch(text -> holdsAnswers(text) || ItemSigns.letterOf(text) > 0);
            if (named || unread || !part.answers().isEmpty()) {
                parts.add(part);
            }
        }
        lines = new ArrayList<>();
    }

    // The name of an exercise in a key may be set in any font, and a page or a text may follow its number.
    private Optional<Name> nameIn(Row row, String nextLine) {
        String text = row.text();
        List<PhraseMatcher.Match> found = words.findIn(text);
        if (found.isEmpty()
                || ItemSigns.numberOf(text) > 0
                || ExerciseBlocks.sectionBefore(
                                text.substring(0, found.getFirst().start()), marking)
                        .isEmpty()) {
            return Optional.empty();
        }
        int number = startOfTheNumber(text, found);
        int end = number + ExerciseBlocks.endOfTheNumber(text.substring(number), marking);
        if (end == number) {
            return Optional.empty();
        }
        // A number of several parts, as 1.2 or 1-2, is not that of its first part.
        end = skip(MORE_PARTS, text, end);
        String after = text.substring(end).strip();
        // A sentence of an answer may go on with the same word, but not when the numbers start again after it.
        boolean goesOn = !lines.isEmpty()
                && Character.isLowerCase(text.charAt(0))
                && paragraphs.isBroken(lines.getLast(), row.inThePage());
        boolean apart = after.isEmpty() || !Character.isLetter(after.charAt(0));
        boolean titled = LineText.startsWithADash(after);
        int afterTheName = skip(AFTER_THE_NAME, text, end);
        boolean numbered = !titled && isNumberedLikeAUnit(text, afterTheName, ItemSigns.numberOf(nextLine));
        int start = titled || numbered ? text.length() : startOfTheAnswers(text, afterTheName);
        Optional<PageLine> answers = lineFrom(row, start);
        String unit =
                titled ? "" : passedBefore(text.substring(afterTheName, start).strip(), numbered);
        int first = answers.map(line -> ItemSigns.numberOf(line.line().text())).orElse(0);
        boolean again = apart && (first == 1 || ItemSigns.numberOf(nextLine) == 1);
        if (goesOn && !again) {
            return Optional.empty();
        }
        return Optional.of(new Name(
                text.substring(number, end),
                titled ? after.substring(1).strip() : "",
                unit,
                row.inThePage().page(),
                answers));
    }

    // A number one before the answers, as in Unit 1. Verbs: 2. is, may be that of an answer, so its text is not lost.
    private static String passedBefore(String passed, boolean numbered) {
        return numbersIn(NUMBER_WITH_A_SIGN, passed).anyMatch(number -> numbered || number == 1) ? passed : "";
    }

    private static int startOfTheNumber(String text, List<PhraseMatcher.Match> words) {
        int number = words.getFirst().end();
        // A short form may follow the word, as in Exercise (EX) 1.
        for (PhraseMatcher.Match match : words) {
            String between = text.substring(Math.min(number, match.start()), match.start());
            if (between.chars().anyMatch(Character::isLetterOrDigit)) {
                break;
            }
            number = match.end();
        }
        return skip(BEFORE_THE_NUMBER, text, number);
    }

    // The place after what a pattern takes at a place of the text; each of these patterns may take nothing.
    private static int skip(Pattern pattern, String text, int from) {
        Matcher taken = pattern.matcher(text).region(from, text.length());
        return taken.lookingAt() ? taken.end() : from;
    }

    // The answers start with the first number or after a colon, and without them right after the name.
    private static int startOfTheAnswers(String text, int name) {
        int first = first(FIRST_ANSWER, text, name);
        int colon = text.indexOf(':', name) + 1;
        // A colon right before the answers, here or on the next line, closes the name; another may stand in an answer.
        int last = text.lastIndexOf(':', first) + 1;
        boolean closes = text.substring(last, first).chars().noneMatch(Character::isLetterOrDigit);
        int earliest = closes ? first : Math.min(first, first(FIRST_TWO, text, name));
        return earliest < (colon > 0 ? colon : text.length()) ? earliest : Math.max(colon, name);
    }

    // The numbers after a name, as in Unit 2. Verbs, are no answers when the next line does not count on from them.
    private static boolean isNumberedLikeAUnit(String text, int name, int next) {
        int[] numbers = numbersIn(NUMBER_WITH_A_SIGN, text.substring(name)).toArray();
        // The first answers may be missing, so the count may start from a number after that of a page.
        int missing =
                numbersIn(NUMBER_AFTER_A_PAGE, text.substring(name)).findFirst().orElse(1) - 1;
        int last = IntStream.of(numbers).reduce(missing, (counted, number) -> number == counted + 1 ? number : counted);
        boolean countsOn = last > missing && next > last;
        // Two numbers with their texts may be answers of a list before another one.
        boolean mayBeAList = first(FIRST_TWO, text, name) < text.length()
                && !ENDS_WITH_A_NUMBER.matcher(text).find();
        return next > 0
                && numbers.length > 0
                && !countsOn
                && !mayBeAList
                && !text.substring(name).contains(":")
                && first(FIRST_ANSWER, text, name) == text.length();
    }

    // The words of a line from a place of its text on: an answer may stand right after a colon, as in 1:1.a.
    private static Optional<PageLine> lineFrom(Row row, int from) {
        String rest = row.text().substring(from).stripLeading();
        if (rest.isEmpty()) {
            return Optional.empty();
        }
        PdfLine line = row.inThePage().line();
        int first = LineText.wordAt(line, row.text().length() - rest.length());
        List<PdfWord> words =
                new ArrayList<>(line.words().subList(first, line.words().size()));
        PdfWord word = words.getFirst();
        words.set(0, new PdfWord(rest.split(" ", 2)[0], word.place(), word.font()));
        return Optional.of(new PageLine(row.inThePage().page(), new PdfLine(words)));
    }

    /** The name of an exercise in the key, the unit or page after it and the answers on its line. */
    private record Name(String number, String title, String unit, int page, Optional<PageLine> answers) {

        private static final Name NONE = new Name("", "", "", 0, Optional.empty());
    }
}
