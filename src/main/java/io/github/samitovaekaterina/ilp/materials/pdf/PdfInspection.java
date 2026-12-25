package io.github.samitovaekaterina.ilp.materials.pdf;

/** What a quick look at a file tells: its pages and whether those looked at have text. */
public record PdfInspection(int pageCount, boolean hasText) {}
