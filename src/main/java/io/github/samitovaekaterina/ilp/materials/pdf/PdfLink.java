package io.github.samitovaekaterina.ilp.materials.pdf;

/** A link of a page to an address on the web and the place where it is pressed. */
public record PdfLink(String address, PdfRect place) {}
