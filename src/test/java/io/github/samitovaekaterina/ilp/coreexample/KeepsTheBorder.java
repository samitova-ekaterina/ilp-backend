package io.github.samitovaekaterina.ilp.coreexample;

import io.github.samitovaekaterina.ilp.common.text.PhraseMatcher;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfDocument;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfPage;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfWord;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Computes with what a core may use: the language, its collections, the common text and the records of PDF. */
public class KeepsTheBorder {

    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private final PhraseMatcher words = new PhraseMatcher(List.of("exercise"));

    private final int[] counts = new int[2];

    /** A kind of a line, to have an enum and a switch over it inside the core. */
    public enum Kind {
        NUMBER,
        WORDS
    }

    /** A result of its own, to have a record inside the core. */
    public record Counted(Kind kind, int lines, float largest) {}

    public Optional<Counted> countsTheLines(PdfDocument document, BooleanSupplier timeIsLeft) {
        List<PdfLine> lines = new ArrayList<>();
        for (PdfPage page : document.pages()) {
            if (!timeIsLeft.getAsBoolean()) {
                return Optional.empty();
            }
            lines.addAll(page.lines());
        }
        Map<Kind, Long> kinds = lines.stream().collect(Collectors.groupingBy(this::kindOf, Collectors.counting()));
        float largest = 0;
        for (PdfLine line : lines) {
            for (PdfWord word : line.words()) {
                largest = Math.max(largest, word.font().size() + word.place().height());
            }
        }
        counts[0] = kinds.getOrDefault(Kind.NUMBER, 0L).intValue();
        counts[1] = lines.size() - counts[0];
        Kind most = counts[0] > counts[1] ? Kind.NUMBER : Kind.WORDS;
        return Optional.of(new Counted(most, lines.size(), largest));
    }

    public String names(Kind kind) {
        String name = switch (kind) {
            case NUMBER -> "a number";
            case WORDS -> "words";
        };
        if (name.isEmpty()) {
            throw new IllegalStateException("A kind without a name: " + kind);
        }
        return new StringBuilder(name).append(' ').append(counts.length).toString();
    }

    private Kind kindOf(PdfLine line) {
        boolean hasNoWord = words.findIn(line.text()).isEmpty();
        return hasNoWord && NUMBER.matcher(line.text()).matches() ? Kind.NUMBER : Kind.WORDS;
    }
}
