package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.common.text.PhraseMatcher;
import io.github.samitovaekaterina.ilp.materials.parsing.core.ExerciseMarking.After;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfColour;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfDocument;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfFilledRectangle;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfFont;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLink;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfPage;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfRect;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfWord;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/** Finds where each exercise of a document starts, by the way the book marks it, and where it ends. */
final class ExerciseBlocks {

    // A word is set in another font than the main text when it is bold or larger than it by more than this, in points.
    private static final float LARGER = 1f;

    // Two lines start at the same place when their left edges differ by no more than this, in points.
    private static final float SAME_EDGE = 12f;

    // The words of a line stand in columns when a gap between two of them is wider than this many sizes of the font.
    private static final float GAP_OF_COLUMNS = 1.5f;

    // The red, green and blue parts of a dark colour add up to less than this.
    private static final int DARK = 120;

    // A filled rectangle that is not higher than this, in points, is a rule under the text and not a background.
    private static final float RULE = 3f;

    // Two fonts are of the same size when their sizes differ by less than this, in points.
    private static final float SAME_SIZE = 0.5f;

    private final List<Row> rows;
    private final List<Optional<Heading>> headings;
    private final BitSet titlesOfAnswers;
    private final Paragraphs paragraphs;

    private ExerciseBlocks(
            List<Row> rows, List<Optional<Heading>> headings, BitSet titlesOfAnswers, Paragraphs paragraphs) {
        this.rows = rows;
        this.headings = headings;
        this.titlesOfAnswers = titlesOfAnswers;
        this.paragraphs = paragraphs;
    }

    /**
     * Splits the document into its exercises by the marking that finds the most of them. Refuses a call without a
     * marking. The words of answers are those of the title of an answer section, whose lines are no headings. An
     * exercise ends before the next heading, a title of answers, a larger line or a numbered title. Stops with
     * {@link ParsingTimeExceededException} and no result when no time is left.
     */
    static DocumentStructure of(
            PdfDocument document,
            List<ExerciseMarking> markings,
            Collection<String> wordsOfAnswers,
            BooleanSupplier timeIsLeft) {
        if (markings.isEmpty()) {
            throw new IllegalArgumentException("No marking of exercises is given");
        }
        List<TextPage> pages = TextPages.of(document);
        List<Row> rows = rowsOf(document, pages, timeIsLeft);
        List<Integer> pagesWithoutText = document.pages().stream()
                .filter(page ->
                        page.lines().stream().allMatch(line -> line.words().isEmpty()))
                .map(PdfPage::number)
                .toList();
        Paragraphs paragraphs = new Paragraphs(pages);
        BitSet titlesOfAnswers = new BitSet();
        BitSet answers = answersOf(rows, new PhraseMatcher(wordsOfAnswers), titlesOfAnswers);
        DocumentStructure best = null;
        for (ExerciseMarking marking : markings) {
            List<Optional<Heading>> headings = headingsOf(rows, marking, answers, timeIsLeft);
            List<ExerciseBlock> exercises =
                    new ExerciseBlocks(rows, headings, titlesOfAnswers, paragraphs).blocks(timeIsLeft);
            if (best == null || exercises.size() > best.exercises().size()) {
                best = new DocumentStructure(marking, exercises, pagesWithoutText);
            }
        }
        return best;
    }

    private List<ExerciseBlock> blocks(BooleanSupplier timeIsLeft) {
        List<ExerciseBlock> blocks = new ArrayList<>();
        Open open = null;
        for (int row = 0; row <= rows.size(); row++) {
            if (open != null && open.endsBefore(row)) {
                ParsingTimeExceededException.throwUnless(timeIsLeft);
                blocks.add(blockOf(open, row));
                open = null;
            }
            Optional<Heading> heading = row < rows.size() ? headings.get(row) : Optional.empty();
            if (heading.isPresent()) {
                open = new Open(row, heading.get());
            } else if (open != null) {
                open.passed(row);
            }
        }
        return blocks;
    }

    private ExerciseBlock blockOf(Open open, int end) {
        Heading heading = open.heading;
        List<PageLine> lines =
                rows.subList(open.start, end).stream().map(Row::inThePage).toList();
        boolean titled = heading.after() != After.TEXT_AFTER_A_COLON;
        List<String> title = new ArrayList<>(List.of(heading.text()));
        rows.subList(open.start + 1, open.endOfTheTitle).forEach(row -> title.add(row.text()));
        // The text after a colon is the start of the instruction and not a title.
        int instruction = titled ? open.endOfTheTitle - open.start : 1;
        return new ExerciseBlock(
                heading.number(),
                titled ? String.join(" ", title).strip() : "",
                titled || heading.text().isEmpty()
                        ? paragraphFrom(lines, instruction)
                        : paragraphFrom(lines, 0, heading.text()),
                lines.getFirst().page(),
                lines);
    }

    private String paragraphFrom(List<PageLine> lines, int first) {
        return first < lines.size()
                ? paragraphFrom(lines, first, lines.get(first).line().text())
                : "";
    }

    private String paragraphFrom(List<PageLine> lines, int first, String start) {
        if (isTheFirstItem(start)) {
            return "";
        }
        StringBuilder paragraph = new StringBuilder(start);
        for (int line = first + 1; line < lines.size(); line++) {
            String text = lines.get(line).line().text();
            if (isTheFirstItem(text) || !paragraphs.goesOn(lines.get(line - 1), lines.get(line), line == first + 1)) {
                break;
            }
            // A word or an address that is divided by a hyphen goes on without a space.
            paragraph.append(endsWithAHyphen(paragraph) ? "" : " ").append(text);
        }
        return paragraph.toString();
    }

    private static boolean endsWithAHyphen(CharSequence text) {
        int last = text.length() - 1;
        return last > 0 && text.charAt(last) == '-' && Character.isLetter(text.charAt(last - 1));
    }

    private static boolean isTheFirstItem(String text) {
        return numberOf(text) == 1 || letterOf(text) == 1;
    }

    // Where the title ends: a large title may take several lines, and this is the one place that says which.
    private int endOfTheTitle(Heading heading, int start) {
        int row = start + 1;
        // A heading that ends with the number has its title on the next line, whatever that line starts with.
        if (heading.after() == After.END_OF_THE_LINE && mayBeInTheTitle(heading, row)) {
            row++;
        }
        while (mayBeInTheTitle(heading, row)
                && rows.get(row).section().isEmpty()
                && (rows.get(row).larger()
                        || paragraphs.isWrapped(
                                rows.get(row - 1).inThePage(), rows.get(row).inThePage()))) {
            row++;
        }
        return row;
    }

    private boolean mayBeInTheTitle(Heading heading, int row) {
        return row < rows.size()
                && headings.get(row).isEmpty()
                && !titlesOfAnswers.get(row)
                && !rows.get(row).caption()
                && isSetLike(heading, rows.get(row));
    }

    private static boolean isSetLike(Heading heading, Row row) {
        PdfFont font = row.line().words().getFirst().font();
        return font.bold() == heading.font().bold()
                && Math.abs(font.size() - heading.font().size()) < SAME_SIZE;
    }

    private static boolean isATitleByItself(Row row) {
        return row.marked() && !row.caption() && (row.larger() || !row.section().isEmpty());
    }

    /** The exercise that is being read: where it started and how far its own items have gone. */
    private final class Open {

        private final int start;
        private final Heading heading;
        private final int endOfTheTitle;
        private final float edge;
        private boolean inTheHeading = true;
        // The number that started the last line of numbered items and the largest one counted inside such lines.
        private int lastNumber;
        private int lastInTheLine;
        private int lastLetter;
        private float numbersAt;
        private float lettersAt;
        // Set when the next item is found ahead and until it is reached: the lines between are looked through once.
        private boolean knownToGoOn;

        private Open(int start, Heading heading) {
            this.start = start;
            this.heading = heading;
            this.endOfTheTitle = endOfTheTitle(heading, start);
            this.edge = rows.get(start).left();
        }

        private boolean endsBefore(int row) {
            if (row == rows.size() || headings.get(row).isPresent() || titlesOfAnswers.get(row)) {
                return true;
            }
            Row line = rows.get(row);
            boolean itsItem = takesAsItsItem(line);
            boolean title = line.marked() && !isOfTheHeading(row) && !itsItem && !continuesTheSection(line);
            return title && isATitle(row, line);
        }

        private void passed(int row) {
            inTheHeading = isOfTheHeading(row);
        }

        // The title belongs to the heading, and so do the bold lines of the size of the text right after it.
        private boolean isOfTheHeading(int row) {
            Row line = rows.get(row);
            return row < endOfTheTitle || (inTheHeading && line.marked() && !line.larger());
        }

        private boolean continuesTheSection(Row line) {
            String section = heading.section();
            return !section.isEmpty() && line.section().startsWith(section + ".");
        }

        private boolean isATitle(int row, Row line) {
            // The caption of an embedded video is never a title.
            if (line.caption()) {
                return false;
            }
            // A larger line and a line with the number of a section always are.
            if (line.larger() || !line.section().isEmpty()) {
                return true;
            }
            // A bold row of a table or of a word bank is not.
            if (line.columns()) {
                return false;
            }
            // A bold line away from the left edge of the exercise is.
            if (!isAt(line, edge)) {
                return true;
            }
            // At the edge it is a title only after the first item, when the items do not go on after it.
            return (lastNumber > 0 || lastLetter > 0) && !goesOnAfter(row);
        }

        // An item carries the next number or the next letter at the place of the earlier ones.
        private boolean takesAsItsItem(Row line) {
            if (hasTheNextNumber(line)) {
                if (lastNumber == 0) {
                    numbersAt = line.left();
                }
                lastNumber = numberOf(line.text());
                lastInTheLine = Math.max(lastInTheLine, lastNumberIn(line.line(), lastNumber));
            } else if (lastLetter == 0 ? hasTheFirstLetter(line) : hasTheNextLetter(line)) {
                if (lastLetter == 0) {
                    lettersAt = line.left();
                }
                lastLetter = letterOf(line.text());
            } else {
                return false;
            }
            knownToGoOn = false;
            return true;
        }

        // A number inside a line may be an item or a word of its text: the next line may go on from either.
        private boolean hasTheNextNumber(Row line) {
            int number = numberOf(line.text());
            if (line.larger()) {
                return false;
            }
            return lastNumber == 0
                    ? number == 1
                    : isAt(line, numbersAt) && number > lastNumber && number <= lastInTheLine + 1;
        }

        private boolean hasTheFirstLetter(Row line) {
            return !line.larger() && !line.columns() && letterOf(line.text()) == 1;
        }

        private boolean hasTheNextLetter(Row line) {
            return !line.larger() && isAt(line, lettersAt) && letterOf(line.text()) == lastLetter + 1;
        }

        private boolean goesOnAfter(int row) {
            for (int next = row + 1; !knownToGoOn && next < rows.size() && !isPastTheExercise(next); next++) {
                Sign sign = signOf(rows.get(next));
                if (sign == Sign.STOPS) {
                    return false;
                }
                knownToGoOn = sign == Sign.GOES_ON;
            }
            return knownToGoOn;
        }

        // A heading, a title of answers and a title that is not a part of the exercise end the search ahead.
        private boolean isPastTheExercise(int row) {
            Row line = rows.get(row);
            boolean title = isATitleByItself(line) && !continuesTheSection(line);
            return headings.get(row).isPresent() || titlesOfAnswers.get(row) || title;
        }

        private Sign signOf(Row line) {
            if (hasTheNextNumber(line)) {
                return Sign.GOES_ON;
            }
            // Another number at the place of the items, not in a row of a table, starts the items of something else.
            boolean number = !line.larger() && numberOf(line.text()) > 0;
            if (number && lastNumber != 0 && isAt(line, numbersAt) && !line.columns()) {
                return Sign.STOPS;
            }
            return lastLetter != 0 && hasTheNextLetter(line) ? Sign.GOES_ON : Sign.NOTHING;
        }
    }

    /** What a line after a bold line says about the items of the exercise. */
    private enum Sign {
        GOES_ON,
        STOPS,
        NOTHING
    }

    private static boolean isAt(Row line, float place) {
        return Math.abs(line.left() - place) <= SAME_EDGE;
    }

    // The number of an item starts a line: up to three digits, then a dot or a bracket; zero when none.
    private static int numberOf(String text) {
        int digits = 0;
        while (digits < text.length() && Character.isDigit(text.charAt(digits))) {
            digits++;
        }
        boolean closed = digits >= 1 && digits <= 3 && isAClosingSign(text, digits);
        boolean partOfANumber = digits + 1 < text.length() && Character.isDigit(text.charAt(digits + 1));
        return closed && !partOfANumber ? Integer.parseInt(text.substring(0, digits)) : 0;
    }

    // The place in the alphabet of a letter that starts a line as the sign of an item; zero when none.
    private static int letterOf(String text) {
        boolean sign = text.length() >= 2
                && isAnEnglishLetter(text.charAt(0))
                && isAClosingSign(text, 1)
                && (text.length() == 2 || Character.isWhitespace(text.charAt(2)));
        return sign ? Character.toLowerCase(text.charAt(0)) - 'a' + 1 : 0;
    }

    private static boolean isAClosingSign(String text, int at) {
        return at < text.length() && (text.charAt(at) == '.' || text.charAt(at) == ')');
    }

    private static boolean isAnEnglishLetter(char sign) {
        return (sign >= 'a' && sign <= 'z') || (sign >= 'A' && sign <= 'Z');
    }

    // Counts on through the words of the line that carry the next numbers, each a word of its own with its sign.
    private static int lastNumberIn(PdfLine line, int first) {
        int last = first;
        for (PdfWord word : line.words().subList(1, line.words().size())) {
            String text = word.text();
            if (numberOf(text) == last + 1 && isAClosingSign(text, text.length() - 1)) {
                last++;
            }
        }
        return last;
    }

    // Marks the lines of the answer sections and, apart, their titles.
    private static BitSet answersOf(List<Row> rows, PhraseMatcher wordsOfAnswers, BitSet titles) {
        BitSet answers = new BitSet();
        boolean inside = false;
        float sizeOfTheTitle = 0;
        String section = "";
        for (int row = 0; row < rows.size(); row++) {
            Row line = rows.get(row);
            boolean title = line.marked() && !wordsOfAnswers.findIn(line.text()).isEmpty();
            // The answers end at a title that is not smaller than their own and is not a part of them.
            if (inside
                    && !title
                    && line.larger()
                    && line.look().size() >= sizeOfTheTitle
                    && !isAPartOf(section, line)) {
                inside = false;
            }
            if (title && !inside) {
                sizeOfTheTitle = line.look().size();
                section = numberAtTheStartOf(line.text());
            }
            inside = inside || title;
            titles.set(row, title);
            answers.set(row, inside);
        }
        return answers;
    }

    // Under a title without a number every numbered title is a part; under a numbered one, those that continue it.
    private static boolean isAPartOf(String section, Row line) {
        return !line.section().isEmpty() && (section.isEmpty() || line.section().startsWith(section + "."));
    }

    private static List<Optional<Heading>> headingsOf(
            List<Row> rows, ExerciseMarking marking, BitSet answers, BooleanSupplier timeIsLeft) {
        PhraseMatcher words = new PhraseMatcher(marking.words());
        List<Optional<Heading>> headings = new ArrayList<>();
        for (int row = 0; row < rows.size(); row++) {
            ParsingTimeExceededException.throwUnless(timeIsLeft);
            headings.add(answers.get(row) ? Optional.empty() : headingOf(rows.get(row), words, marking));
        }
        return headings;
    }

    private static Optional<Heading> headingOf(Row row, PhraseMatcher words, ExerciseMarking marking) {
        List<PhraseMatcher.Match> found = words.findIn(row.text());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        PhraseMatcher.Match word = found.getFirst();
        PdfFont font = wordAt(row.line(), word.start()).font();
        Optional<String> section = sectionBefore(row.text().substring(0, word.start()), marking);
        if (section.isEmpty() || !isMarked(font, row.look().main())) {
            return Optional.empty();
        }
        String before = section.get();
        String rest = row.text().substring(word.end()).stripLeading();
        int end = endOfTheNumber(rest, marking);
        if (end == 0) {
            return Optional.empty();
        }
        String number = rest.substring(0, end);
        String after = rest.substring(end).strip();
        return afterTheNumber(after, marking)
                .map(kind -> new Heading(before, number, textAfterTheSign(after, kind), kind, font));
    }

    private static PdfWord wordAt(PdfLine line, int place) {
        PdfWord at = line.words().getFirst();
        int start = 0;
        for (PdfWord word : line.words()) {
            if (start <= place) {
                at = word;
            }
            start += word.text().length() + 1;
        }
        return at;
    }

    // The number of a section before the word, empty when nothing stands there; none when other text does.
    private static Optional<String> sectionBefore(String before, ExerciseMarking marking) {
        if (before.isBlank()) {
            return Optional.of("");
        }
        String text = before.stripLeading();
        String number = numberAtTheStartOf(text);
        int end = afterTheSign(text, number.length());
        boolean only =
                !number.isEmpty() && end < text.length() && text.substring(end).isBlank();
        return only && marking.sectionNumberBefore() ? Optional.of(number) : Optional.empty();
    }

    // Where the number ends in the text after the word: digits and, where allowed, one letter; zero when none.
    private static int endOfTheNumber(String text, ExerciseMarking marking) {
        int end = 0;
        while (end < text.length() && Character.isDigit(text.charAt(end))) {
            end++;
        }
        if (end == 0 || !isALetterOrADigit(text, end)) {
            return end;
        }
        boolean oneLetter = isAnEnglishLetter(text.charAt(end)) && !isALetterOrADigit(text, end + 1);
        return oneLetter && marking.letterInNumber() ? end + 1 : 0;
    }

    private static boolean isALetterOrADigit(String text, int at) {
        return at < text.length() && Character.isLetterOrDigit(text.charAt(at));
    }

    private static Optional<After> afterTheNumber(String rest, ExerciseMarking marking) {
        After after = null;
        if (rest.isEmpty()) {
            after = After.END_OF_THE_LINE;
        } else if (rest.startsWith("-") || rest.startsWith("\u2013")) {
            after = After.TITLE_AFTER_A_HYPHEN;
        } else if (rest.startsWith(":")) {
            after = After.TEXT_AFTER_A_COLON;
        }
        return Optional.ofNullable(after).filter(marking.after()::contains);
    }

    private static String textAfterTheSign(String rest, After after) {
        return after == After.END_OF_THE_LINE ? "" : rest.substring(1).strip();
    }

    private static List<Row> rowsOf(PdfDocument document, List<TextPage> pages, BooleanSupplier timeIsLeft) {
        List<Row> rows = new ArrayList<>();
        for (int page = 0; page < pages.size(); page++) {
            PdfPage seen = document.pages().get(page);
            TextPage text = pages.get(page);
            // The dark backgrounds of a page are picked once, not for every line.
            List<PdfRect> dark = seen.filledRectangles().stream()
                    .filter(filled -> isDark(filled.colour()) && filled.place().height() > RULE)
                    .map(PdfFilledRectangle::place)
                    .toList();
            for (PdfLine line : text.lines()) {
                // A page may have so many links that the time is asked at every line.
                ParsingTimeExceededException.throwUnless(timeIsLeft);
                rows.add(rowOf(line, text, dark, seen.links()));
            }
        }
        return rows;
    }

    private static Row rowOf(PdfLine line, TextPage page, List<PdfRect> dark, List<PdfLink> links) {
        String text = line.text();
        String section = sectionOf(text);
        List<PdfWord> words = line.words();
        // The number of a section may be set in the font of the text while its title is bold.
        List<PdfWord> title = section.isEmpty() || words.size() == 1 ? words : words.subList(1, words.size());
        boolean marked = title.stream().allMatch(word -> isMarked(word.font(), page.mainSize()));
        float size = words.stream()
                .map(word -> word.font().size())
                .max(Float::compare)
                .orElseThrow();
        Look look = new Look(
                page.mainSize(),
                size,
                marked,
                marked && size > page.mainSize() + LARGER,
                isACaptionOfAVideo(line, dark, links),
                isSetInColumns(words, size));
        return new Row(page.number(), line, text, line.place().left(), look, section);
    }

    private static boolean isMarked(PdfFont font, float mainSize) {
        return font.bold() || font.size() > mainSize + LARGER;
    }

    // The number of a section, of two parts or more, when the line starts with it and goes on after a space.
    private static String sectionOf(String text) {
        String number = numberAtTheStartOf(text);
        int end = afterTheSign(text, number.length());
        boolean title = number.contains(".") && end < text.length() && Character.isWhitespace(text.charAt(end));
        return title ? number : "";
    }

    // A dot or a colon may close the number of a section.
    private static int afterTheSign(String text, int end) {
        return text.startsWith(".", end) || text.startsWith(":", end) ? end + 1 : end;
    }

    // Digits and the dots between them, such as 1.2.3: a dot belongs to the number only before a digit.
    private static String numberAtTheStartOf(String text) {
        int end = 0;
        while (end < text.length() && Character.isDigit(text.charAt(end))) {
            end++;
        }
        while (end > 0
                && end + 1 < text.length()
                && text.charAt(end) == '.'
                && Character.isDigit(text.charAt(end + 1))) {
            end += 2;
            while (end < text.length() && Character.isDigit(text.charAt(end))) {
                end++;
            }
        }
        return text.substring(0, end);
    }

    private static boolean isSetInColumns(List<PdfWord> words, float size) {
        for (int word = 1; word < words.size(); word++) {
            PdfRect before = words.get(word - 1).place();
            if (words.get(word).place().left() - (before.left() + before.width()) > GAP_OF_COLUMNS * size) {
                return true;
            }
        }
        return false;
    }

    // The title of an embedded video is printed on a dark background that is a link.
    private static boolean isACaptionOfAVideo(PdfLine line, List<PdfRect> dark, List<PdfLink> links) {
        PdfRect place = line.place();
        float x = place.left() + place.width() / 2;
        float y = place.top() + place.height() / 2;
        // The links are asked only on a page that has a dark background.
        boolean inALink = !dark.isEmpty() && links.stream().anyMatch(link -> holds(link.place(), x, y));
        return inALink && dark.stream().anyMatch(filled -> holds(filled, x, y));
    }

    private static boolean isDark(PdfColour colour) {
        return colour != null && colour.red() + colour.green() + colour.blue() < DARK;
    }

    private static boolean holds(PdfRect place, float x, float y) {
        return x >= place.left()
                && x <= place.left() + place.width()
                && y >= place.top()
                && y <= place.top() + place.height();
    }

    /** A line of the text with what the rules ask about it. */
    private record Row(int page, PdfLine line, String text, float left, Look look, String section) {

        private PageLine inThePage() {
            return new PageLine(page, line);
        }

        private boolean marked() {
            return look.marked();
        }

        private boolean larger() {
            return look.larger();
        }

        private boolean caption() {
            return look.caption();
        }

        private boolean columns() {
            return look.columns();
        }
    }

    /** How a line looks against the main text of its page. */
    private record Look(float main, float size, boolean marked, boolean larger, boolean caption, boolean columns) {}

    /** The heading of an exercise: the section before it, its number, the text after it and its font. */
    private record Heading(String section, String number, String text, After after, PdfFont font) {}
}
