package io.github.samitovaekaterina.ilp.materials.pdf;

/** A PDF that could not be read to the end; each reason has a class of its own. */
public abstract class PdfException extends RuntimeException {

    protected PdfException(String message) {
        super(message);
    }
}
