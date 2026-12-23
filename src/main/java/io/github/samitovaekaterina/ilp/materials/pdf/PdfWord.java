package io.github.samitovaekaterina.ilp.materials.pdf;

/** A word of a page; its place goes from the baseline up by the size of the font. */
public record PdfWord(String text, PdfRect place, PdfFont font) {}
