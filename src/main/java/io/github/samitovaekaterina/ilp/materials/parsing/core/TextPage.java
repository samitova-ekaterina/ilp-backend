package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import java.util.List;

/** The text lines of a page and the most frequent size of the lines of the page, in points. */
record TextPage(int number, float mainSize, List<PdfLine> lines) {

    TextPage {
        lines = List.copyOf(lines);
    }
}
