package io.github.samitovaekaterina.ilp.materials.pdf;

/** The time given for the reading ended before the reading itself. */
public class ReadingTimeExceededException extends PdfException {

    public ReadingTimeExceededException() {
        super("The time for reading the PDF is over");
    }
}
