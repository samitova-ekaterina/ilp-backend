package io.github.samitovaekaterina.ilp.materials.pdf;

/** The file is not a PDF or is damaged. */
public class UnreadablePdfException extends PdfException {

    /** Creates the refusal. The reason goes to the log, so it holds no words of the file. */
    public UnreadablePdfException(String reason) {
        super("The PDF cannot be read: " + reason);
    }
}
