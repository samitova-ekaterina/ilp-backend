package io.github.samitovaekaterina.ilp.materials.pdf;

/** A filled rectangle of a page, such as a mark under a word; the colour of a pattern is null. */
public record PdfFilledRectangle(PdfRect place, PdfColour colour) {}
