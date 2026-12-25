package io.github.samitovaekaterina.ilp.materials.pdf;

/** The owner of the file forbids taking its text. */
public class ExtractionForbiddenException extends PdfException {

    public ExtractionForbiddenException() {
        super("The owner of the PDF forbids taking its text");
    }
}
