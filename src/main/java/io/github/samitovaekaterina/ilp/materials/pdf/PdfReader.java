package io.github.samitovaekaterina.ilp.materials.pdf;

import java.nio.file.Path;
import java.util.function.BooleanSupplier;

/** Reads PDF files for the upload and for the parsing, so that neither of them knows the library behind it. */
public interface PdfReader {

    /**
     * Counts the pages and looks for text up to the first page that has it. In a file with more than {@code mostPages}
     * pages looks for no text. Refuses a file that is damaged, is locked or forbids taking its text with a
     * {@link PdfException}. Stops with {@link ReadingTimeExceededException} when {@code timeIsLeft} says so. Does not ask
     * for the time after the last order.
     */
    PdfInspection inspect(Path file, int mostPages, BooleanSupplier timeIsLeft);

    /**
     * Reads the whole document. Asks {@code timeIsLeft} at every part of the file, order and letter, and after each page.
     * Stops with {@link ReadingTimeExceededException} when it is not. Refuses the same files as the inspection. Refuses
     * also a fault on a page that the inspection did not reach.
     */
    PdfDocument read(Path file, BooleanSupplier timeIsLeft);
}
