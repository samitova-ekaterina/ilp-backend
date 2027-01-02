package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reads the instruction, the word bank, the items and their options inside the borders of an exercise. */
final class ExerciseReader {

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
        boolean startsWithAnItem = isTheFirstItem(start);
        List<PageLine> unread = new ArrayList<>(startsWithAnItem ? lines.subList(0, 1) : List.of());
        for (int piece = paragraph.size(); piece < others.size(); piece++) {
            if (piece < bank.start() || piece >= bank.end()) {
                unread.add(others.get(piece).line());
            }
        }
        unread.addAll(outside.unread());
        return new ExerciseBody(
                startsWithAnItem ? "" : joined(start, paragraph),
                bank.lines().stream().flatMap(piece -> piece.cells().stream()).toList(),
                common.texts(),
                items,
                unread,
                outside.notes());
    }

    private List<Piece> instructionIn(String start, PageLine heading, List<Piece> pieces) {
        if (isTheFirstItem(start)) {
            return List.of();
        }
        int taken = 0;
        while (taken < pieces.size()) {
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
        // After the last item stands the end of the exercise, which has no number.
        List<ItemStart> places = new ArrayList<>(starts);
        places.add(new ItemStart(lines.size(), 0));
        boolean boldInside = isBoldInsideMost(lines, places);
        for (int next = 1; next < places.size(); next++) {
            ItemStart start = places.get(next - 1);
            ItemStart after = places.get(next);
            // A bold line inside an item that is bold itself, or as most of the items have, is no title.
            boolean boldIsNoTitle =
                    boldInside || LineText.isBold(lines.get(start.line()).line());
            List<Piece> more = linesOfAnItem(lines, start.line(), after.line(), boldIsNoTitle, outside);
            // The last word of the line may be a number only when its item goes on after it.
            List<Piece> inTheLine =
                    piecesByNumbers(lines.get(start.line()), start.number(), after.number(), more.isEmpty() ? 1 : 0);
            for (int piece = 0; piece + 1 < inTheLine.size(); piece++) {
                items.add(itemOf(start.number() + piece, List.of(inTheLine.get(piece)), outside));
            }
            List<Piece> ofTheLastOne = new ArrayList<>(List.of(inTheLine.getLast()));
            ofTheLastOne.addAll(more);
            items.add(itemOf(start.number() + inTheLine.size() - 1, ofTheLastOne, outside));
        }
        return items;
    }

    // All the lines up to the next item belong to the item, but for notes and for what starts something else.
    private List<Piece> linesOfAnItem(
            List<PageLine> lines, int start, int end, boolean boldIsNoTitle, Outside outside) {
        List<Piece> taken = new ArrayList<>();
        PageLine item = lines.get(start);
        boolean last = end == lines.size();
        String optionBefore = "";
        PageLine before = item;
        float left = item.line().place().left();
        double size = item.line().words().stream()
                .mapToDouble(word -> word.font().size())
                .min()
                .orElseThrow();
        boolean over = false;
        for (int next = start + 1; next < end; next++) {
            PageLine line = lines.get(next);
            String text = line.line().text();
            double largest = LineText.sizeOf(line.line());
            boolean anOption = isAnOption(text, optionBefore);
            optionBefore = anOption ? text : optionBefore;
            // The options may be set smaller than the item; any other smaller line is a note.
            if (largest < size - LineText.SAME_SIZE && !anOption) {
                outside.notes().add(line);
                continue;
            }
            over = over || (!anOption && startsSomethingElse(item.page(), left, before, line, boldIsNoTitle, last));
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

    // After an option only a letter of the same case is one, or the first letter again when no other came after it.
    private static boolean isAnOption(String text, String optionBefore) {
        int letter = ItemSigns.letterOf(text);
        return letter > 0
                && (optionBefore.isEmpty()
                        || OptionList.areOfOneList(text, optionBefore)
                        || (letter == 1 && ItemSigns.letterOf(optionBefore) == 1));
    }

    // Another number at the place of the items, a bold title, or after the last item a line further to the left.
    private boolean startsSomethingElse(
            int page, float left, PageLine before, PageLine line, boolean boldIsNoTitle, boolean afterTheLast) {
        if (paragraphs.isBroken(before, line)) {
            return false;
        }
        float further = left - line.line().place().left();
        boolean aNumber = ItemSigns.numberOf(line.line().text()) > 0 && Math.abs(further) <= LineText.SAME_EDGE;
        boolean aTitle = !boldIsNoTitle && LineText.isBold(line.line());
        return aNumber || aTitle || (afterTheLast && line.page() == page && further > FURTHER_LEFT);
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
    private static boolean isBoldInsideMost(List<PageLine> lines, List<ItemStart> places) {
        int withABoldLine = 0;
        for (int next = 1; next < places.size(); next++) {
            int start = places.get(next - 1).line();
            boolean bold = !LineText.isBold(lines.get(start).line())
                    && lines.subList(start + 1, places.get(next).line()).stream()
                            .anyMatch(inside -> LineText.isBold(inside.line()));
            withABoldLine += bold ? 1 : 0;
        }
        return withABoldLine * 2 > places.size() - 1;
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
    private static List<Piece> piecesByNumbers(PageLine line, int number, int numberAfter, int notLookedAt) {
        List<Piece> pieces = new ArrayList<>();
        Piece whole = Piece.whole(line);
        int start = 0;
        // The last place of each number that stands apart from its text.
        Map<Integer, Integer> lastApart = new HashMap<>();
        for (int word = 1; word < whole.to(); word++) {
            lastApart.put(ItemSigns.numberAlone(whole.words().get(word).text()), word);
        }
        for (int word = 1; word < whole.to(); word++) {
            int next = number + pieces.size() + 1;
            String text = whole.words().get(word).text();
            // In the last line a number without a gap before it may be a word of the text.
            boolean anItem = numberAfter == 0 ? whole.startsACell(word) : next < numberAfter;
            // A number close to its text may be a word too, as in 2.nd book, when the same number stands apart later.
            boolean sure = ItemSigns.numberAlone(text) == next
                    ? word + notLookedAt < whole.to()
                    : ItemSigns.numberOf(text) == next && lastApart.getOrDefault(next, word) <= word;
            if (anItem && sure) {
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
