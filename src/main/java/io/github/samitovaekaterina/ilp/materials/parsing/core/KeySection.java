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

/** Divides an answer section into the parts that are named by exercises. */
final class KeySection {

    // As 1. red, 1-3. red, 1 - 3 red or (1) red, but not as the number of a page; after other words only with a text.
    private static final Pattern NUMBERED = Pattern.compile("^\\(?\\d+([^\\d\\s\\p{L}]|\\s[" + LineText.DASHES
            + "]\\s*\\d)|\\s\\(?\\d+([" + LineText.DASHES + ".)]\\S*\\s|[.)]\\p{Ll})");
    // The first answer on the line of a name or a title stands right after it, after another number or after a sign.
    private static final Pattern FIRST_ANSWER =
            Pattern.compile("(^|[:)]|\\d,?\\s)[^\\p{L}\\d:)]*(?=\\d+([.)](\\s+\\S|[^\\s\\d])|\\s?[" + LineText.DASHES
                    + "]\\s*(?!\\d+\\W*$)\\S)|(a|(?<!\\p{Pd}\\s)A)[.)]\\s)");
    // The first two numbers on a line start its answers after any words, as in Verbs 1. Time: noon 2. green.
    private static final Pattern FIRST_TWO = Pattern.compile("\\s(?=1[.)]\\D(?:(?!\\s[12][.)]).)*+\\s2[.)])");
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
                section.name = next.orElse(new Name("", "", 0, answers));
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
        Optional<PageLine> answers = titled ? Optional.empty() : lineFrom(row, startOfTheAnswers(text, end));
        int first = answers.map(line -> ItemSigns.numberOf(line.line().text())).orElse(0);
        boolean again = apart && (first == 1 || ItemSigns.numberOf(nextLine) == 1);
        if (goesOn && !again) {
            return Optional.empty();
        }
        return Optional.of(new Name(
                text.substring(number, end),
                titled ? after.substring(1).strip() : "",
                row.inThePage().page(),
                answers));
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

    // The answers start after the first colon or with the first number, and without them right after the name.
    private static int startOfTheAnswers(String text, int end) {
        int name = skip(AFTER_THE_NAME, text, end);
        int colon = text.indexOf(':', end) + 1;
        int first = Math.min(first(FIRST_ANSWER, text, name), first(FIRST_TWO, text, name));
        return first < (colon > 0 ? colon : text.length()) ? first : Math.max(colon, name);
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

    /** The name of an exercise in the key and the answers on the same line. */
    private record Name(String number, String title, int page, Optional<PageLine> answers) {

        private static final Name NONE = new Name("", "", 0, Optional.empty());
    }
}
