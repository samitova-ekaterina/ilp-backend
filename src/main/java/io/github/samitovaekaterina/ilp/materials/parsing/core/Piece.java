package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfRect;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfWord;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Some words of a line that stand together. */
record Piece(PageLine line, int from, int to) {

    // The words of a line stand in cells when a gap between two of them is wider than this many sizes of the font.
    private static final float GAP_OF_CELLS = 1.5f;

    static Piece whole(PageLine line) {
        return new Piece(line, 0, line.line().words().size());
    }

    List<PdfWord> words() {
        return line.line().words().subList(from, to);
    }

    String text() {
        return textOf(words());
    }

    PageLine asALine() {
        return new PageLine(line.page(), new PdfLine(words()));
    }

    Piece cut(int start, int end) {
        return new Piece(line, from + start, from + end);
    }

    boolean startsACell(int word) {
        PdfRect before = words().get(word - 1).place();
        float gap = words().get(word).place().left() - before.left() - before.width();
        return gap > GAP_OF_CELLS * words().get(word).font().size();
    }

    List<String> cells() {
        List<String> cells = new ArrayList<>();
        int start = 0;
        for (int word = 1; word <= words().size(); word++) {
            if (word == words().size() || startsACell(word)) {
                cells.add(textOf(words().subList(start, word)));
                start = word;
            }
        }
        return cells;
    }

    private static String textOf(List<PdfWord> words) {
        return words.stream().map(PdfWord::text).collect(Collectors.joining(" "));
    }
}
