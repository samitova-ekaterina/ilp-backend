package io.github.samitovaekaterina.ilp.materials.pdf;

/** How a word looks; the size is the one seen on the page, in points to a tenth. */
public record PdfFont(boolean bold, boolean italic, float size) {}
