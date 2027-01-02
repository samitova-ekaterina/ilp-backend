package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.common.text.PhraseMatcher;
import io.github.samitovaekaterina.ilp.materials.parsing.core.ExerciseBlocks.Row;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfWord;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Divides an answer section into the parts that are named by exercises. */
final class KeySection {

    // As 1. red, 1-3. red or (1) red, but not as the number of a page; after other words only with a text.
    private static final Pattern NUMBERED =
            Pattern.compile("^\\(?\\d+[^\\d\\s\\p{L}]|\\s\\(?\\d+[" + LineText.DASHES + ".)]\\S*\\s");
    // The answers on the line of their title start after its words, its own number or a sign.
    private static final Pattern AFTER_THE_TITLE =
            Pattern.compile("(^|[:)]|\\d\\s)[^\\p{L}\\d:)]*\\d+[" + LineText.DASHES + ".)]\\s*\\S");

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
            List<Row> rows, ExerciseMarking marking, PhraseMatcher wordsOfAnswers, Paragraphs paragraphs) {
        KeySection section = new KeySection(marking, paragraphs);
        String title = rows.getFirst().text();
        String afterTheWords =
                title.substring(wordsOfAnswers.findIn(title).getFirst().end());
        for (int at = 0; at < rows.size(); at++) {
            Row row = rows.get(at);
            Optional<Name> next =
                    section.nameIn(row, at + 1 < rows.size() ? rows.get(at + 1).text() : "");
            if (next.isPresent() || (at > 0 && row.look().larger())) {
                section.close();
                section.name = next.orElse(Name.NONE);
                section.name.answers().ifPresent(section.lines::add);
            } else if (at > 0 || AFTER_THE_TITLE.matcher(afterTheWords).find()) {
                // The title of the answers has the first line, and the answers may follow it there.
                section.lines.add(row.inThePage());
            }
        }
        section.close();
        return section.parts;
    }

    private void close() {
        String title = name.title();
        // The text after the colon is a title when the answers start on the next line.
        if (name.answers().isPresent()
                && lines.size() > 1
                && !ItemSigns.standInside(lines.getFirst().line().text())
                && ItemSigns.numberOf(lines.get(1).line().text()) == 1) {
            title = lines.removeFirst().line().text();
        }
        if (!lines.isEmpty() || !name.number().isEmpty()) {
            int page = name.number().isEmpty() ? lines.getFirst().page() : name.page();
            KeyPart part = KeyPartReader.read(name.number(), title, page, lines, paragraphs);
            if (!name.number().isEmpty()
                    || !part.answers().isEmpty()
                    || part.unread().stream()
                            .anyMatch(text -> NUMBERED.matcher(text).find())) {
                parts.add(part);
            }
        }
        lines = new ArrayList<>();
    }

    // The name of an exercise in a key may be set in any font, and a page or a text may follow its number.
    private Optional<Name> nameIn(Row row, String nextLine) {
        List<PhraseMatcher.Match> found = words.findIn(row.text());
        if (found.isEmpty()
                || ItemSigns.numberOf(row.text()) > 0
                || ExerciseBlocks.sectionBefore(
                                row.text().substring(0, found.getFirst().start()), marking)
                        .isEmpty()) {
            return Optional.empty();
        }
        int number = startOfTheNumber(row.text(), found);
        int end = number + ExerciseBlocks.endOfTheNumber(row.text().substring(number), marking);
        if (end == number) {
            return Optional.empty();
        }
        // A number of several parts, as 1.2 or 1-2, is not that of its first part.
        while (end + 1 < row.text().length()
                && ("." + LineText.DASHES).indexOf(row.text().charAt(end)) >= 0
                && Character.isDigit(row.text().charAt(end + 1))) {
            end += 2;
        }
        String after = row.text().substring(end).strip();
        // A sentence of an answer may go on with the same word, but not when the numbers start again after it.
        boolean goesOn = !lines.isEmpty()
                && Character.isLowerCase(row.text().charAt(0))
                && paragraphs.isBroken(lines.getLast(), row.inThePage());
        boolean apart = after.isEmpty() || !Character.isLetter(after.charAt(0));
        String afterTheColon = after.substring(after.indexOf(':') + 1).strip();
        boolean again = apart && (ItemSigns.numberOf(afterTheColon) == 1 || ItemSigns.numberOf(nextLine) == 1);
        if (goesOn && !again) {
            return Optional.empty();
        }
        boolean titled = LineText.startsWithADash(after);
        return Optional.of(new Name(
                row.text().substring(number, end),
                titled ? after.substring(1).strip() : "",
                row.inThePage().page(),
                titled ? Optional.empty() : answersAfter(row, end)));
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
        while (number < text.length()
                && text.charAt(number) != ':'
                && !Character.isLetterOrDigit(text.charAt(number))) {
            number++;
        }
        return number;
    }

    // The answers start after the first colon or, without it, with the first number or right after the name.
    private static Optional<PageLine> answersAfter(Row row, int end) {
        List<PdfWord> all = new ArrayList<>(row.inThePage().line().words());
        int word = LineText.wordAt(row.inThePage().line(), end - 1);
        int first = word + 1;
        boolean inBrackets = false;
        for (int at = word; at < all.size(); at++) {
            // The number of a page may stand in brackets, as in (page 3).
            inBrackets = inBrackets || all.get(at).text().startsWith("(");
            if (at > word && !inBrackets && ItemSigns.numberOf(all.get(at).text()) > 0) {
                first = at;
                break;
            }
            if (all.get(at).text().contains(":")) {
                PdfWord sign = all.get(at);
                String rest = sign.text().substring(sign.text().indexOf(':') + 1);
                // The first answer may stand right after the colon, as in 1:1.a.
                all.set(at, new PdfWord(rest, sign.place(), sign.font()));
                first = rest.isEmpty() ? at + 1 : at;
                break;
            }
            if (inBrackets && all.get(at).text().endsWith(")")) {
                inBrackets = false;
                first = at + 1;
            }
        }
        return first < all.size()
                ? Optional.of(new PageLine(row.inThePage().page(), new PdfLine(all.subList(first, all.size()))))
                : Optional.empty();
    }

    /** The name of an exercise in the key and the answers on the same line. */
    private record Name(String number, String title, int page, Optional<PageLine> answers) {

        private static final Name NONE = new Name("", "", 0, Optional.empty());
    }
}
