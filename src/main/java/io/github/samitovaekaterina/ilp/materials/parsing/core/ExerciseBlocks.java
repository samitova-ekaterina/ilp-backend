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
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds where each exercise of a document starts, by the way the book marks it, and where it ends. */
final class ExerciseBlocks {

    // A word is set in another font than the main text when it is bold or larger than it by more than this, in points.
    private static final float LARGER = 1f;

    // A line stands to the right of the numbers of the items when it starts after them by more than this, in points.
    private static final float FURTHER_RIGHT = 2f;

    // The red, green and blue parts of a dark colour add up to less than this.
    private static final int DARK = 120;

    // A filled rectangle that is not higher than this, in points, is a rule under the text and not a background.
    private static final float RULE = 3f;

    // A word with a small letter longer than those of a title, such as for or the, or a short sign of a page, as p. 60.
    private static final Pattern WORD_OF_A_SENTENCE =
            Pattern.compile("(?<!\\p{L})\\p{Ll}{4}|(?<![^\\s(])(\\p{Ll})\\1?\\.?\\s*\\d");

    private static final Pattern AFTER_A_SMALL_WORD = Pattern.compile("\\.?\\s?\\d|\\s\\p{L}");
    private static final Pattern AFTER_A_CAPITAL_WORD = Pattern.compile("\\.\\s?\\d");

    // A place to fill in next to a word: not an answer written on its line, as __am__, and not an empty one.
    private static final String PLACE = "(_{3,}+|\\.{4,}+|\\u2026{2,}+)";
    private static final Pattern PLACE_TO_FILL_IN = Pattern.compile(
            "(?<=\\p{L}[^\\p{L}_]?\\s)" + PLACE + "(?!\\p{L})|(?<![\\p{L}_.\\u2026])" + PLACE + "(?=\\p{P}?\\s\\p{L})");
    // In a key a few hyphens say that no word is needed, so only a longer row of them next to a word is a place.
    private static final Pattern HYPHENS_TO_FILL_IN =
            Pattern.compile("(?<=\\p{L}\\s)-{5,}+(?!\\p{L})|(?<!\\S)-{5,}+(?=\\s\\p{L})");

    private final List<Row> rows;
    private final List<Optional<Heading>> headings;
    private final PhraseMatcher wordsOfAnswers;
    private final BitSet titlesOfAnswers = new BitSet();
    private final BitSet answers;
    private final Paragraphs paragraphs;
    private final ExerciseReader reader;
    private final ExerciseMarking marking;
    private final List<ExerciseBlock> blocks = new ArrayList<>();
    private final List<Integer> starts = new ArrayList<>();

    private ExerciseBlocks(
            List<Row> rows,
            List<Optional<Heading>> headings,
            WordsOfAKey words,
            Paragraphs paragraphs,
            ExerciseMarking marking) {
        this.rows = rows;
        this.headings = headings;
        this.wordsOfAnswers = words.ofTheTitle();
        this.answers = answersOf(rows, headings, words, titlesOfAnswers);
        answers.stream().forEach(row -> headings.set(row, Optional.empty()));
        this.paragraphs = paragraphs;
        this.reader = new ExerciseReader(paragraphs);
        this.marking = marking;
    }

    /**
     * Splits the document into its exercises by the marking that finds the most of them. Refuses a call without a
     * marking. The words of answers are in the title of an answer section, whose lines are no headings. Those of a
     * reference, as is, tell a sentence that sends to it. An exercise ends before the next heading, a title of answers,
     * a larger line or a numbered title. Stops with {@link ParsingTimeExceededException} when no time is left.
     */
    static DocumentStructure of(
            PdfDocument document,
            List<ExerciseMarking> markings,
            Collection<String> wordsOfAnswers,
            Collection<String> wordsOfAReference,
            BooleanSupplier timeIsLeft) {
        if (markings.isEmpty()) {
            throw new IllegalArgumentException("No marking of exercises is given");
        }
        List<TextPage> pages = TextPages.of(document);
        List<Row> rows = rowsOf(document, pages, timeIsLeft);
        Paragraphs paragraphs = new Paragraphs(pages);
        WordsOfAKey words = new WordsOfAKey(new PhraseMatcher(wordsOfAnswers), new PhraseMatcher(wordsOfAReference));
        List<ExerciseBlocks> found = new ArrayList<>();
        for (ExerciseMarking marking : markings) {
            List<Optional<Heading>> headings = headingsOf(rows, marking, timeIsLeft);
            ExerciseBlocks next = new ExerciseBlocks(rows, headings, words, paragraphs, marking);
            next.find(timeIsLeft);
            found.add(next);
        }
        // Of two markings that find as many exercises the first one is taken.
        ExerciseBlocks best = Collections.max(found, Comparator.comparingInt(blocks -> blocks.blocks.size()));
        return best.withTheAnswers(new AnswerKinds(document, timeIsLeft), document.pagesWithoutText(), timeIsLeft);
    }

    private void find(BooleanSupplier timeIsLeft) {
        Open open = null;
        for (int row = 0; row <= rows.size(); row++) {
            if (open != null && open.endsBefore(row)) {
                ParsingTimeExceededException.throwUnless(timeIsLeft);
                blocks.add(blockOf(open, row));
                starts.add(open.start);
                ParsingTimeExceededException.throwUnless(timeIsLeft);
                open = null;
            }
            Optional<Heading> heading = row < rows.size() ? headings.get(row) : Optional.empty();
            if (heading.isPresent()) {
                open = new Open(row, heading.get());
            }
        }
    }

    // An answer section belongs to the exercises between it and the section before it.
    private DocumentStructure withTheAnswers(
            AnswerKinds kinds, List<Integer> pagesWithoutText, BooleanSupplier timeIsLeft) {
        List<ExerciseBlock> exercises = new ArrayList<>(blocks);
        List<KeyPart> others = new ArrayList<>();
        int first = 0;
        int end = 0;
        for (int start = answers.nextSetBit(0); start >= 0; start = answers.nextSetBit(end)) {
            ParsingTimeExceededException.throwUnless(timeIsLeft);
            end = answers.nextClearBit(start);
            // No exercise starts in the answers, so the search gives the place before which all start earlier.
            int last = -Collections.binarySearch(starts, start) - 1;
            List<KeyPart> parts = new ArrayList<>(KeySection.partsOf(
                    rows.subList(start, end), titlesOfAnswers.get(start, end), marking, wordsOfAnswers, paragraphs));
            boolean named = parts.stream().anyMatch(part -> !part.number().isEmpty());
            List<Integer> places = named ? AnswerKey.partsFor(exercises.subList(first, last), parts) : List.of();
            for (int exercise = 0; exercise < places.size(); exercise++) {
                int part = places.get(exercise);
                if (part >= 0) {
                    ExerciseBlock block = exercises.get(first + exercise);
                    KeyPart key = parts.get(part);
                    exercises.set(first + exercise, block.with(key.of(kinds.kindOf(block.body(), key))));
                    parts.set(part, KeyPart.none());
                }
            }
            parts.stream().filter(part -> !part.isNone()).forEach(others::add);
            // A title over nothing, as in a list of contents, leaves the exercises to the next section.
            first = named ? last : first;
        }
        ParsingTimeExceededException.throwUnless(timeIsLeft);
        return new DocumentStructure(marking, exercises, others, pagesWithoutText);
    }

    private ExerciseBlock blockOf(Open open, int end) {
        Heading heading = open.heading;
        List<PageLine> lines =
                rows.subList(open.start, end).stream().map(Row::inThePage).toList();
        boolean titled = heading.after() != After.TEXT_AFTER_A_COLON;
        // A bold first item looks like one more line of the title.
        int firstItem = open.items.isEmpty() ? end : open.items.getFirst().line();
        int endOfTheTitle = Math.min(open.endOfTheTitle, firstItem);
        List<String> title = new ArrayList<>(List.of(heading.text()));
        rows.subList(open.start + 1, endOfTheTitle).forEach(row -> title.add(row.text()));
        // The text after a colon is the start of the instruction and not a title.
        int first = titled ? endOfTheTitle - open.start : 1;
        String start = titled ? "" : heading.text();
        List<ItemStart> items = open.items.stream()
                .map(item -> new ItemStart(item.line() - open.start, item.number()))
                .toList();
        return new ExerciseBlock(
                heading.number(),
                titled ? String.join(" ", title).strip() : "",
                lines.getFirst().page(),
                lines,
                reader.read(lines, start, first, items),
                KeyPart.none(),
                open.isCutOffAt(end));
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
                && (rows.get(row).look().larger()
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
                && !rows.get(row).look().caption()
                && isSetLike(heading, rows.get(row));
    }

    private static boolean isSetLike(Heading heading, Row row) {
        PdfFont font = row.inThePage().line().words().getFirst().font();
        return font.bold() == heading.font().bold()
                && Math.abs(font.size() - heading.font().size()) < LineText.SAME_SIZE;
    }

    // A larger line and a line with the number of a section always are, and the caption of an embedded video never.
    private static boolean isATitleByItself(Row row) {
        return row.look().marked()
                && !row.look().caption()
                && (row.look().larger() || !row.section().isEmpty());
    }

    /** The exercise that is being read: where it started and how far its own items have gone. */
    private final class Open {

        private final int start;
        private final Heading heading;
        private final int endOfTheTitle;
        private final float edge;
        private final List<ItemStart> items = new ArrayList<>();
        private boolean inTheHeading = true;
        // The number that started the last line of numbered items and the largest one counted inside such lines.
        private int lastNumber;
        private int lastInTheLine;
        private int lastLetter;
        private float numbersAt;
        private float lettersAt;
        // Set when the next item is found ahead and until it is reached: the lines between are looked through once.
        private boolean knownToGoOn;
        // The bold lines inside the last item, and the fewest of them that an item before it had.
        private int boldLines;
        private int fewestBoldLines;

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
            boolean itsItem = takesAsItsItem(row, line);
            boolean title = line.look().marked() && !isOfTheHeading(row) && !itsItem && !continuesTheSection(line);
            if (title && isATitle(row, line)) {
                return true;
            }
            boldLines += title ? 1 : 0;
            inTheHeading = isOfTheHeading(row);
            return false;
        }

        // The title belongs to the heading, and so do the bold lines of the size of the text right after it.
        private boolean isOfTheHeading(int row) {
            Row line = rows.get(row);
            return row < endOfTheTitle
                    || (inTheHeading && line.look().marked() && !line.look().larger());
        }

        private boolean continuesTheSection(Row line) {
            return !heading.section().isEmpty() && isAPartOf(heading.section(), line);
        }

        private boolean isATitle(int row, Row line) {
            if (isATitleByItself(line)) {
                return true;
            }
            // The caption of a video, a row of a table or of a word bank and the end of a sentence are not.
            if (line.look().caption()
                    || line.look().columns()
                    || paragraphs.isBroken(rows.get(row - 1).inThePage(), line.inThePage())) {
                return false;
            }
            // Before the first item a bold line away from the left edge of the exercise is.
            if (lastNumber == 0 && lastLetter == 0) {
                return !isAt(line, edge);
            }
            // After it a bold line is when the items do not go on, unless each item before had such a line.
            return !isGivenForTheItem(row, line) && !goesOnAfter(row);
        }

        // A given word stands to the right of the numbers, or right before a place to fill in.
        private boolean isGivenForTheItem(int row, Row line) {
            boolean toTheRight = line.left() > numbersAt + FURTHER_RIGHT;
            return boldLines < fewestBoldLines
                    && (toTheRight
                            || (row + 1 < rows.size()
                                    && ExerciseItem.holdsAGap(rows.get(row + 1).text())));
        }

        // An item carries the next number or the next letter at the place of the earlier ones.
        private boolean takesAsItsItem(int row, Row line) {
            int letter = ItemSigns.letterOf(line.text());
            if (hasTheNextNumber(line)) {
                if (lastNumber == 0) {
                    numbersAt = line.left();
                }
                lastNumber = ItemSigns.numberOf(line.text());
                items.add(new ItemStart(row, lastNumber));
                lastInTheLine =
                        Math.max(lastInTheLine, lastNumberIn(line.inThePage().line(), lastNumber));
                fewestBoldLines = items.size() == 2 ? boldLines : Math.min(fewestBoldLines, boldLines);
                boldLines = 0;
            } else if (lastLetter == 0
                    ? letter == 1 && !line.look().larger() && !line.look().columns()
                    : hasTheNextLetter(line)) {
                if (lastLetter == 0) {
                    lettersAt = line.left();
                }
                lastLetter = letter;
            } else {
                return false;
            }
            knownToGoOn = false;
            return true;
        }

        // A number inside a line may be an item or a word of its text: the next line may go on from either.
        private boolean hasTheNextNumber(Row line) {
            int number = ItemSigns.numberOf(line.text());
            boolean next = lastNumber == 0
                    ? number == 1
                    : isAt(line, numbersAt) && number > lastNumber && number <= lastInTheLine + 1;
            return next && !line.look().larger();
        }

        private boolean hasTheNextLetter(Row line) {
            return !line.look().larger() && isAt(line, lettersAt) && ItemSigns.letterOf(line.text()) == lastLetter + 1;
        }

        private boolean goesOnAfter(int row) {
            for (int next = row + 1; !knownToGoOn && next < rows.size() && !isPastTheExercise(next); next++) {
                Row line = rows.get(next);
                // Another number at the place of the items, but not in a table, starts the items of something else.
                boolean number = lastNumber != 0
                        && !line.look().larger()
                        && !line.look().columns()
                        && isAt(line, numbersAt)
                        && ItemSigns.numberOf(line.text()) > 0;
                knownToGoOn = hasTheNextNumber(line) || (!number && lastLetter != 0 && hasTheNextLetter(line));
                if (number && !knownToGoOn) {
                    return false;
                }
            }
            return knownToGoOn;
        }

        // A bold line in the size of the text ended the exercise, and the first number after that line is one.
        private boolean isCutOffAt(int end) {
            for (int next = end; next < rows.size() && !isPastTheExercise(next); next++) {
                int number = ItemSigns.numberOf(rows.get(next).text());
                if (next > end && number > 0) {
                    return number == 1;
                }
            }
            return false;
        }

        // A heading, a title of answers and a title that is not a part of the exercise end the search ahead.
        private boolean isPastTheExercise(int row) {
            Row line = rows.get(row);
            boolean title = isATitleByItself(line) && !continuesTheSection(line);
            return headings.get(row).isPresent() || titlesOfAnswers.get(row) || title;
        }
    }

    private static boolean isAt(Row line, float place) {
        return Math.abs(line.left() - place) <= LineText.SAME_EDGE;
    }

    // Counts on through the words of the line that carry the next numbers with their signs.
    private static int lastNumberIn(PdfLine line, int first) {
        int last = first;
        for (PdfWord word : line.words().subList(1, line.words().size())) {
            if (ItemSigns.numberOf(word.text()) == last + 1) {
                last++;
            }
        }
        return last;
    }

    // Marks the lines of the answer sections and, apart, their titles.
    private static BitSet answersOf(
            List<Row> rows, List<Optional<Heading>> headings, WordsOfAKey words, BitSet titles) {
        BitSet answers = new BitSet();
        Set<String> seen = new HashSet<>();
        boolean inside = false;
        float sizeOfTheTitle = 0;
        boolean afterAReference = false;
        String section = "";
        for (int row = 0; row < rows.size(); row++) {
            Row line = rows.get(row);
            // With a new exercise right after it, a line has no answers under it and only sends to them.
            String next = row + 1 < rows.size()
                    ? headings.get(row + 1).map(Heading::number).orElse("")
                    : "";
            boolean between = !inside && !next.isEmpty() && !seen.contains(AnswerKey.anyCase(next));
            boolean title = line.look().marked() && isATitleOfAnswers(line, headings.get(row), words, between);
            headings.get(row).ifPresent(heading -> seen.add(AnswerKey.anyCase(heading.number())));
            if (title && !inside) {
                sizeOfTheTitle = line.look().size();
                section = numberAtTheStartOf(line.text());
            }
            // The answers end at a title that is not smaller than their own and is not a part of them.
            boolean large = line.look().larger() && line.look().size() >= sizeOfTheTitle;
            boolean exercise =
                    inside && headings.get(row).isPresent() && isToFillIn(rows, headings, row, afterAReference);
            afterAReference = title
                    && line.text().endsWith(".")
                    && WORD_OF_A_SENTENCE.matcher(line.text()).find();
            boolean ends = exercise || (large && !isAPartOf(section, line));
            inside = title || (inside && !ends);
            titles.set(row, title);
            answers.set(row, inside);
        }
        return answers;
    }

    // Several places to fill in, in most items of its first list, tell that the exercise is no part of a key. One place
    // tells it only in a sentence right after a line that sends, since an open answer may have such a place too.
    private static boolean isToFillIn(
            List<Row> rows, List<Optional<Heading>> headings, int heading, boolean afterAReference) {
        List<String> parts = partsOfTheFirstList(rows, headings, heading);
        int items = 0;
        int places = 0;
        Set<Integer> filled = new HashSet<>();
        for (String part : parts) {
            items += ItemSigns.numberOf(part) > 0 ? 1 : 0;
            if (items > 0 && hasAPlaceToFillIn(part)) {
                places++;
                filled.add(items);
            }
        }
        boolean several = places > 1 || (afterAReference && places == 1 && Paragraphs.endsASentence(parts.getLast()));
        return several && filled.size() * 2 > items;
    }

    // The items under a heading up to the next title or the next list, each from its number, and the lines around them.
    private static List<String> partsOfTheFirstList(List<Row> rows, List<Optional<Heading>> headings, int heading) {
        List<String> parts = new ArrayList<>();
        boolean started = false;
        for (int row = heading + 1; row < rows.size() && headings.get(row).isEmpty(); row++) {
            int number = ItemSigns.numberOf(rows.get(row).text());
            if (isATitleByItself(rows.get(row)) || (number == 1 && started)) {
                break;
            }
            started |= number > 0;
            parts.addAll(partsByNumbers(rows.get(row), number));
        }
        return parts;
    }

    // The text of a line cut before each word that carries the next number.
    private static List<String> partsByNumbers(Row row, int first) {
        List<String> parts = new ArrayList<>();
        int next = first + 1;
        int start = 0;
        int at = 0;
        for (PdfWord word : row.inThePage().line().words()) {
            if (ItemSigns.numberOf(word.text()) == next) {
                parts.add(row.text().substring(start, at));
                start = at;
                next++;
            }
            at += word.text().length() + 1;
        }
        parts.add(row.text().substring(start));
        return parts;
    }

    private static boolean hasAPlaceToFillIn(String text) {
        return PLACE_TO_FILL_IN.matcher(text).find()
                || HYPHENS_TO_FILL_IN.matcher(text).find();
    }

    // The words alone are a title; an exercise, an item or a sentence with them only sends to the answers.
    private static boolean isATitleOfAnswers(Row line, Optional<Heading> name, WordsOfAKey words, boolean between) {
        String text = name.map(Heading::text).orElse(line.text());
        List<PhraseMatcher.Match> found = words.ofTheTitle().findIn(text);
        if (found.isEmpty()) {
            return false;
        }
        boolean first = text.substring(0, found.getFirst().start()).chars().noneMatch(Character::isLetter);
        String after = text.substring(found.getFirst().end());
        boolean closes = after.chars().noneMatch(Character::isLetter);
        boolean answered = KeySection.isAnswered(
                words.ofTheTitle(), text, first && line.look().larger());
        boolean sentence = Paragraphs.endsASentence(text) && !text.endsWith(":") && !answered;
        // A larger title may end with a dot, as Answer Key for Unit 1. does, but its words have capital letters.
        boolean named = first && !WORD_OF_A_SENTENCE.matcher(after).find() && !words.refersIn(after);
        boolean sends =
                line.look().larger() ? sentence && !named : sentence || (!first && ItemSigns.numberOf(text) > 0);
        // A larger line that ends with the words is a title even there, as in Unit 3 Answer Key.
        boolean capital = Character.isUpperCase(text.charAt(found.getFirst().start()));
        boolean likely = !between || (closes && capital && line.look().larger());
        return (first && closes) || (likely && name.isEmpty() && !sends);
    }

    // Under a title without a number every numbered title is a part; under a numbered one, those that continue it.
    private static boolean isAPartOf(String section, Row line) {
        boolean goesOn = line.section().startsWith(section) && line.section().startsWith(".", section.length());
        return !line.section().isEmpty() && (section.isEmpty() || goesOn);
    }

    private static List<Optional<Heading>> headingsOf(
            List<Row> rows, ExerciseMarking marking, BooleanSupplier timeIsLeft) {
        PhraseMatcher words = new PhraseMatcher(marking.words());
        List<Optional<Heading>> headings = new ArrayList<>();
        for (int row = 0; row < rows.size(); row++) {
            headings.add(headingOf(rows.get(row), words, marking));
            ParsingTimeExceededException.throwUnless(timeIsLeft);
        }
        return headings;
    }

    private static Optional<Heading> headingOf(Row row, PhraseMatcher words, ExerciseMarking marking) {
        List<PhraseMatcher.Match> found = words.findIn(row.text());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        PhraseMatcher.Match word = found.getFirst();
        PdfLine line = row.inThePage().line();
        PdfFont font = line.words().get(LineText.wordAt(line, word.start())).font();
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
                .map(kind -> new Heading(
                        before,
                        number,
                        after.isEmpty() ? "" : after.substring(1).strip(),
                        kind,
                        font));
    }

    // The number of a section before the word, empty when nothing stands there; none when other text does.
    static Optional<String> sectionBefore(String before, ExerciseMarking marking) {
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
    static int endOfTheNumber(String text, ExerciseMarking marking) {
        int end = ItemSigns.digitsFrom(0, text);
        if (end == 0 || !isALetterOrADigit(text, end)) {
            return end;
        }
        boolean oneLetter = ItemSigns.isAnEnglishLetter(text.charAt(end)) && !isALetterOrADigit(text, end + 1);
        return oneLetter && marking.letterInNumber() ? end + 1 : 0;
    }

    private static boolean isALetterOrADigit(String text, int at) {
        return at < text.length() && Character.isLetterOrDigit(text.charAt(at));
    }

    private static Optional<After> afterTheNumber(String rest, ExerciseMarking marking) {
        After after = null;
        if (rest.isEmpty()) {
            after = After.END_OF_THE_LINE;
        } else if (LineText.startsWithADash(rest)) {
            after = After.TITLE_AFTER_A_HYPHEN;
        } else if (rest.startsWith(":")) {
            after = After.TEXT_AFTER_A_COLON;
        }
        return Optional.ofNullable(after).filter(marking.after()::contains);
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
                rows.add(rowOf(line, text, dark, seen.links()));
                // A page may have so many links that the time is asked at every line.
                ParsingTimeExceededException.throwUnless(timeIsLeft);
            }
            ParsingTimeExceededException.throwUnless(timeIsLeft);
        }
        return rows;
    }

    private static Row rowOf(PdfLine line, TextPage page, List<PdfRect> dark, List<PdfLink> links) {
        PageLine seen = new PageLine(page.number(), line);
        String text = line.text();
        String section = sectionOf(text);
        List<PdfWord> words = line.words();
        // The number of a section may be set in the font of the text while its title is bold.
        List<PdfWord> title = section.isEmpty() || words.size() == 1 ? words : words.subList(1, words.size());
        boolean marked = title.stream().allMatch(word -> isMarked(word.font(), page.mainSize()));
        float size = LineText.sizeOf(line);
        Look look = new Look(
                page.mainSize(),
                size,
                marked,
                marked && size > page.mainSize() + LARGER,
                isACaptionOfAVideo(line, dark, links),
                Piece.whole(seen).cells().size() > 1);
        return new Row(seen, text, line.place().left(), look, section);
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
        int end = ItemSigns.digitsFrom(0, text);
        while (end > 0
                && end + 1 < text.length()
                && text.charAt(end) == '.'
                && Character.isDigit(text.charAt(end + 1))) {
            end = ItemSigns.digitsFrom(end + 1, text);
        }
        return text.substring(0, end);
    }

    // The title of an embedded video is printed on a dark background that is a link.
    private static boolean isACaptionOfAVideo(PdfLine line, List<PdfRect> dark, List<PdfLink> links) {
        PdfRect place = line.place();
        // The links are asked only on a page that has a dark background.
        boolean inALink = !dark.isEmpty() && links.stream().anyMatch(link -> holdsTheMiddle(link.place(), place));
        return inALink && dark.stream().anyMatch(filled -> holdsTheMiddle(filled, place));
    }

    private static boolean isDark(PdfColour colour) {
        return colour != null && colour.red() + colour.green() + colour.blue() < DARK;
    }

    static boolean holdsTheMiddle(PdfRect place, PdfRect of) {
        float x = of.left() + of.width() / 2;
        float y = of.top() + of.height() / 2;
        return x >= place.left()
                && x <= place.left() + place.width()
                && y >= place.top()
                && y <= place.top() + place.height();
    }

    /** The words of the title of an answer section, and those of a sentence that sends to it. */
    private record WordsOfAKey(PhraseMatcher ofTheTitle, PhraseMatcher ofAReference) {

        // A word with a capital letter may be of a title, as Is or Part P, so it refers only as P. 60.
        boolean refersIn(String text) {
            Matcher small = AFTER_A_SMALL_WORD.matcher(text);
            Matcher capital = AFTER_A_CAPITAL_WORD.matcher(text);
            return ofAReference.findIn(text).stream()
                    .anyMatch(word -> (Character.isLowerCase(text.charAt(word.start())) ? small : capital)
                            .region(word.end(), text.length())
                            .lookingAt());
        }
    }

    /** A line of the text with what the rules ask about it. */
    record Row(PageLine inThePage, String text, float left, Look look, String section) {}

    /** How a line looks against the main text of its page. */
    record Look(float main, float size, boolean marked, boolean larger, boolean caption, boolean columns) {}

    /** The heading of an exercise: the section before it, its number, the text after it and its font. */
    private record Heading(String section, String number, String text, After after, PdfFont font) {}
}
