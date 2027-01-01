package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.common.text.PhraseMatcher;
import io.github.samitovaekaterina.ilp.materials.parsing.core.ExerciseBlocks.Row;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfWord;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Divides an answer section into the parts that are named by exercises. */
final class KeySection {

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
    static List<KeyPart> partsOf(List<Row> rows, ExerciseMarking marking, Paragraphs paragraphs) {
        KeySection section = new KeySection(marking, paragraphs);
        for (Row row : rows) {
            Optional<Name> next = section.nameIn(row);
            if (next.isPresent() || row.larger()) {
                section.close();
                section.name = next.orElse(Name.NONE);
                section.name.answers().ifPresent(section.lines::add);
            } else {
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
                && !holdsANumber(lines.getFirst())
                && startsWithOne(lines.get(1))) {
            title = lines.removeFirst().line().text();
        }
        if (!lines.isEmpty() || !name.number().isEmpty()) {
            int page = name.number().isEmpty() ? lines.getFirst().page() : name.page();
            KeyPart part = KeyPartReader.read(name.number(), title, page, lines, paragraphs);
            if (!name.number().isEmpty() || !part.answers().isEmpty()) {
                parts.add(part);
            }
        }
        lines = new ArrayList<>();
    }

    private static boolean holdsANumber(PageLine line) {
        return line.line().words().stream().anyMatch(word -> ItemSigns.numberOf(word.text()) > 0);
    }

    private static boolean startsWithOne(PageLine line) {
        return ItemSigns.numberOf(line.line().text()) == 1;
    }

    // The name of an exercise in a key may be set in any font, and a page or a text may follow its number.
    private Optional<Name> nameIn(Row row) {
        List<PhraseMatcher.Match> found = words.findIn(row.text());
        if (found.isEmpty()
                || isOfAnAnswer(row)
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
                && ".-\u2013".indexOf(row.text().charAt(end)) >= 0
                && Character.isDigit(row.text().charAt(end + 1))) {
            end += 2;
        }
        String after = row.text().substring(end).strip();
        boolean titled = after.startsWith("-") || after.startsWith("\u2013");
        return Optional.of(new Name(
                row.text().substring(number, end),
                titled ? after.substring(1).strip() : "",
                row.page(),
                titled ? Optional.empty() : answersAfter(row, end)));
    }

    // An answer may start with the same word, or a sentence of it may go on with the word.
    private boolean isOfAnAnswer(Row row) {
        boolean goesOn = !lines.isEmpty() && paragraphs.isBroken(lines.getLast(), row.inThePage());
        return ItemSigns.numberOf(row.text()) > 0
                || (goesOn && Character.isLowerCase(row.text().charAt(0)));
    }

    private static int startOfTheNumber(String text, List<PhraseMatcher.Match> words) {
        int number = words.getFirst().end();
        // A short form may follow the word, as in Exercise (EX) 1.
        for (PhraseMatcher.Match match : words) {
            String between = text.substring(Math.min(number, match.start()), match.start());
            number = holdsNoWord(between) ? match.end() : number;
        }
        while (number < text.length() && isBetweenTheWordAndTheNumber(text.charAt(number))) {
            number++;
        }
        return number;
    }

    private static boolean isBetweenTheWordAndTheNumber(char sign) {
        return sign != ':' && !Character.isLetterOrDigit(sign);
    }

    private static boolean holdsNoWord(String text) {
        return text.chars().noneMatch(Character::isLetterOrDigit);
    }

    // The answers start after the first colon or, without it, with the first number or right after the name.
    private static Optional<PageLine> answersAfter(Row row, int end) {
        List<PdfWord> all = row.line().words();
        // The word with the number: as many words stand before it as spaces.
        int word = (int)
                row.text().substring(0, end).chars().filter(sign -> sign == ' ').count();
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
                first = at + 1;
                break;
            }
            if (inBrackets && all.get(at).text().endsWith(")")) {
                inBrackets = false;
                first = at + 1;
            }
        }
        return first < all.size()
                ? Optional.of(new PageLine(row.page(), new PdfLine(all.subList(first, all.size()))))
                : Optional.empty();
    }

    /** The name of an exercise in the key and the answers on the same line. */
    private record Name(String number, String title, int page, Optional<PageLine> answers) {

        private static final Name NONE = new Name("", "", 0, Optional.empty());
    }
}
