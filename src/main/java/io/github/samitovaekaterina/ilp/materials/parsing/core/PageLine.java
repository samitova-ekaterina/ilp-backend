package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;

/** A line of the text and the number of the page it stands on. */
record PageLine(int page, PdfLine line) {}
