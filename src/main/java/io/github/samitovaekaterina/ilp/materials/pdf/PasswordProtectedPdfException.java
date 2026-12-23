package io.github.samitovaekaterina.ilp.materials.pdf;

/** The file opens only with a password. */
public class PasswordProtectedPdfException extends PdfException {

    public PasswordProtectedPdfException() {
        super("The PDF needs a password");
    }
}
