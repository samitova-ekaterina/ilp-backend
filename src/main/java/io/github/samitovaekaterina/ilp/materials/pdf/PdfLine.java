package io.github.samitovaekaterina.ilp.materials.pdf;

import java.util.List;
import java.util.stream.Collectors;

/** The words that stand on one line of a page, from left to right. */
public record PdfLine(List<PdfWord> words) {

    public PdfLine {
        words = List.copyOf(words);
    }

    public String text() {
        return words.stream().map(PdfWord::text).collect(Collectors.joining(" "));
    }

    public PdfRect place() {
        return words.stream().map(PdfWord::place).reduce(PdfRect::with).orElseThrow();
    }
}
