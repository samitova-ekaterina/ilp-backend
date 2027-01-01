package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.DoubleStream;

/** Reads the instruction, the word bank, the items and their options inside the borders of an exercise. */
final class ExerciseReader {

    // A line is set smaller than another one when its size is less by more than this, in points.
    private static final float SMALLER = 0.5f;

    // Two lines start at the same place when their left edges differ by no more than this, in points.
    private static final float SAME_EDGE = 12f;

    // After the last item a line that starts to its left by more than this, in points, is not a part of it.
    private static final float FURTHER_LEFT = 2f;

    // A word of a bank may be a phrase of up to this many words.
    private static final int LONGEST_PHRASE = 3;

    private static final String SIGNS_OF_A_SENTENCE = ".,?!:;=_\u2026\"\u201c\u201d";

    private final Paragraphs paragraphs;
    private final Map<Integer, Integer> itemsOfThePage = new HashMap<>();

    ExerciseReader(Paragraphs paragraphs) {
        this.paragraphs = paragraphs;
    }

    // The start is the text after the colon of the heading; the first line is the one right after the heading.
    ExerciseBody read(List<PageLine> lines, String start, int first, List<ItemStart> starts) {
        int end = starts.isEmpty() ? lines.size() : starts.getFirst().line();
        List<Piece> before = lines.subList(Math.min(first, end), end).stream()
                .map(Piece::whole)
                .toList();
        Outside outside = new Outside(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        List<ExerciseItem> items = itemsOf(lines, starts, outside);
        long withOptions =
                items.stream().filter(item -> !item.options().isEmpty()).count();
        // When most of the items have options of their own, a list before them is that of an example.
        boolean mayBeCommon = !items.isEmpty() && withOptions * 2 <= items.size();
        OptionList common = mayBeCommon ? OptionList.in(before, paragraphs) : OptionList.none(before);
        // A common list and a list of one item are both those of a group of items, and the groups are not known.
        boolean ofGroups = !common.texts().isEmpty() && withOptions > 0;
        if (ofGroups) {
            items.replaceAll(ExerciseItem::withoutOptions);
            outside.unread().addAll(outside.options());
        }
        common = ofGroups || common.isOfSeveralLists() ? OptionList.none(before) : common;
        List<Piece> others = new ArrayList<>(common.before());
        others.addAll(common.after());
        // A row of words before items without gaps may be the head of a table.
        boolean mayHaveABank = items.stream().anyMatch(ExerciseItem::hasAGap);
        Bank bank = mayHaveABank ? bankIn(others) : new Bank(others.size(), List.of());
        List<Piece> paragraph = instructionIn(
                start,
                lines.getFirst(),
                common.before().subList(0, Math.min(common.before().size(), bank.start())));
        List<PageLine> unread = new ArrayList<>(isTheFirstItem(start) ? lines.subList(0, 1) : List.of());
        for (int piece = paragraph.size(); piece < others.size(); piece++) {
            if (piece < bank.start() || piece >= bank.end()) {
                unread.add(others.get(piece).line());
            }
        }
        unread.addAll(outside.unread());
        return new ExerciseBody(
                isTheFirstItem(start) ? "" : joined(start, paragraph),
                bank.lines().stream().flatMap(piece -> piece.cells().stream()).toList(),
                common.texts(),
                items,
                unread,
                outside.notes());
    }

    private List<Piece> instructionIn(String start, PageLine heading, List<Piece> pieces) {
        int taken = 0;
        while (taken < pieces.size() && !isTheFirstItem(start)) {
            Piece piece = pieces.get(taken);
            // The heading is a line of the paragraph when the paragraph starts after its colon.
            int known = taken + (start.isEmpty() ? 0 : 1);
            PageLine last = taken == 0 ? heading : pieces.get(taken - 1).line();
            if (isTheFirstItem(piece.text()) || (known > 0 && !paragraphs.goesOn(last, piece.line(), known == 1))) {
                break;
            }
            taken++;
        }
        return pieces.subList(0, taken);
    }

    private static boolean isTheFirstItem(String text) {
        return ItemSigns.numberOf(text) == 1 || ItemSigns.letterOf(text) == 1;
    }

    private List<ExerciseItem> itemsOf(List<PageLine> lines, List<ItemStart> starts, Outside outside) {
        List<ExerciseItem> items = new ArrayList<>();
        boolean boldInside = isBoldInsideMost(lines, starts);
        for (int next = 0; next < starts.size(); next++) {
            ItemStart start = starts.get(next);
            boolean last = next + 1 == starts.size();
            int numberAfter = last ? 0 : starts.get(next + 1).number();
            List<Piece> inTheLine = piecesByNumbers(lines.get(start.line()), start.number(), numberAfter);
            for (int piece = 0; piece + 1 < inTheLine.size(); piece++) {
                items.add(itemOf(start.number() + piece, List.of(inTheLine.get(piece)), outside));
            }
            int end = last ? lines.size() : starts.get(next + 1).line();
            List<Piece> ofTheLastOne = new ArrayList<>(List.of(inTheLine.getLast()));
            ofTheLastOne.addAll(linesOfAnItem(lines, start.line(), end, boldInside, outside));
            items.add(itemOf(start.number() + inTheLine.size() - 1, ofTheLastOne, outside));
        }
        return items;
    }

    // All the lines up to the next item belong to the item, but for notes and for what starts something else.
    private List<Piece> linesOfAnItem(List<PageLine> lines, int start, int end, boolean boldInside, Outside outside) {
        List<Piece> taken = new ArrayList<>();
        PageLine item = lines.get(start);
        boolean last = end == lines.size();
        String firstLetter = "";
        PageLine before = item;
        double size = sizesOf(item).min().orElseThrow();
        boolean over = false;
        for (int next = start + 1; next < end; next++) {
            PageLine line = lines.get(next);
            String text = line.line().text();
            double largest = sizesOf(line).max().orElseThrow();
            boolean anOption = isAnOption(text, firstLetter);
            firstLetter = anOption ? text : firstLetter;
            // The options may be set smaller than the item; any other smaller line is a note.
            if (largest < size - SMALLER && !anOption) {
                outside.notes().add(line);
                continue;
            }
            over = over || (!anOption && startsSomethingElse(item, before, line, boldInside, last));
            if (over || isTheNumberOfAPage(lines, next)) {
                outside.unread().add(line);
            } else {
                taken.add(Piece.whole(line));
                size = anOption ? Math.min(size, largest) : size;
            }
            before = line;
        }
        return taken;
    }

    // After the first option only a letter of the same case is an option.
    private static boolean isAnOption(String text, String firstLetter) {
        return ItemSigns.letterOf(text) > 0 && (firstLetter.isEmpty() || OptionList.areOfOneList(text, firstLetter));
    }

    // Another number at the place of the items, a bold title, or after the last item a line further to the left.
    private boolean startsSomethingElse(
            PageLine item, PageLine before, PageLine line, boolean boldInside, boolean afterTheLast) {
        if (paragraphs.isBroken(before, line)) {
            return false;
        }
        float further = item.line().place().left() - line.line().place().left();
        boolean aNumber = ItemSigns.numberOf(line.line().text()) > 0 && Math.abs(further) <= SAME_EDGE;
        boolean aTitle = isBold(line) && !isBold(item) && !boldInside;
        return aNumber || aTitle || (afterTheLast && line.page() == item.page() && further > FURTHER_LEFT);
    }

    private static boolean isBold(PageLine line) {
        return line.line().words().stream().allMatch(word -> word.font().bold());
    }

    // A number alone on the first or the last line of a page or of the exercise.
    private static boolean isTheNumberOfAPage(List<PageLine> lines, int at) {
        int page = lines.get(at).page();
        boolean atAnEnd = at + 1 == lines.size()
                || lines.get(at + 1).page() != page
                || lines.get(at - 1).page() != page;
        return atAnEnd && lines.get(at).line().text().chars().allMatch(Character::isDigit);
    }

    // When most of the items have a bold line inside, it is a word given for the item and not a title.
    private static boolean isBoldInsideMost(List<PageLine> lines, List<ItemStart> starts) {
        int withABoldLine = 0;
        for (int next = 0; next < starts.size(); next++) {
            int start = starts.get(next).line();
            int end = next + 1 == starts.size()
                    ? lines.size()
                    : starts.get(next + 1).line();
            boolean bold = !isBold(lines.get(start))
                    && lines.subList(start + 1, end).stream().anyMatch(ExerciseReader::isBold);
            withABoldLine += bold ? 1 : 0;
        }
        return withABoldLine * 2 > starts.size();
    }

    private static DoubleStream sizesOf(PageLine line) {
        return line.line().words().stream().mapToDouble(word -> word.font().size());
    }

    private ExerciseItem itemOf(int number, List<Piece> pieces, Outside outside) {
        OptionList options = OptionList.in(pieces, paragraphs);
        options.after().forEach(piece -> outside.unread().add(piece.line()));
        outside.options().addAll(options.lines());
        int page = pieces.getFirst().line().page();
        return new ExerciseItem(
                number,
                ItemSigns.afterTheNumber(joined("", options.before())),
                options.texts(),
                page,
                itemsOfThePage.merge(page, 1, Integer::sum),
                pieces.size());
    }

    // Takes the lines that follow each other and hold the most words.
    private Bank bankIn(List<Piece> pieces) {
        Bank best = new Bank(pieces.size(), List.of());
        int mostWords = 1;
        int start = 0;
        for (int next = 0; next <= pieces.size(); next++) {
            if (next < pieces.size() && isOfABank(pieces, next)) {
                continue;
            }
            List<String> cells = pieces.subList(start, next).stream()
                    .flatMap(piece -> piece.cells().stream())
                    .toList();
            long single = cells.stream().filter(cell -> !cell.contains(" ")).count();
            // Most of the cells of a bank are single words.
            if (cells.size() > mostWords && single * 2 > cells.size()) {
                best = new Bank(start, pieces.subList(start, next));
                mostWords = cells.size();
            }
            start = next + 1;
        }
        return best;
    }

    private boolean isOfABank(List<Piece> pieces, int at) {
        List<String> cells = pieces.get(at).cells();
        boolean words = cells.stream()
                .allMatch(cell -> cell.split(" ").length <= LONGEST_PHRASE
                        && cell.chars().noneMatch(sign -> SIGNS_OF_A_SENTENCE.indexOf(sign) >= 0));
        boolean alone = cells.size() == 1;
        // The last word of a sentence may stand alone on its line.
        boolean endOfASentence = alone
                && at > 0
                && paragraphs.isBroken(pieces.get(at - 1).line(), pieces.get(at).line());
        return words && !(alone && cells.getFirst().contains(" ")) && !endOfASentence;
    }

    // Cuts the line of an item before the next numbers in it, when the next line goes on after them.
    private static List<Piece> piecesByNumbers(PageLine line, int number, int numberAfter) {
        List<Piece> pieces = new ArrayList<>();
        Piece whole = Piece.whole(line);
        int start = 0;
        for (int word = 1; word + 1 < whole.to(); word++) {
            int next = number + pieces.size() + 1;
            // In the last line a number without a gap before it may be a word of the text.
            boolean anItem = numberAfter == 0 ? whole.startsACell(word) : next < numberAfter;
            if (anItem && ItemSigns.numberAlone(whole.words().get(word).text()) == next) {
                pieces.add(new Piece(line, start, word));
                start = word;
            }
        }
        pieces.add(new Piece(line, start, whole.to()));
        return pieces;
    }

    private static String joined(String start, List<Piece> pieces) {
        StringBuilder text = new StringBuilder(start);
        pieces.forEach(piece -> LineText.append(text, piece.text()));
        return text.toString();
    }

    /** The lines that no rule took and, apart, the notes set smaller than the items and the lines of options. */
    private record Outside(List<PageLine> unread, List<PageLine> notes, List<PageLine> options) {}

    /** The lines of a word bank and the place of the first of them. */
    private record Bank(int start, List<Piece> lines) {

        private int end() {
            return start + lines.size();
        }
    }
}
