package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.pdf.ExtractionForbiddenException;
import io.github.samitovaekaterina.ilp.materials.pdf.PasswordProtectedPdfException;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfInspection;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfReader;
import io.github.samitovaekaterina.ilp.materials.pdf.ReadingTimeExceededException;
import io.github.samitovaekaterina.ilp.materials.pdf.UnreadablePdfException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.BooleanSupplier;

/** Decides whether an uploaded file can become a material. */
public class UploadedFileCheck {

    // A textbook takes less than a second: only a file made to hold the server needs longer.
    private static final Duration LONGEST_CHECK = Duration.ofSeconds(30);

    private final PdfReader reader;

    private final int maxSizeBytes;

    private final int maxPages;

    private final Clock clock;

    public UploadedFileCheck(PdfReader reader, int maxSizeBytes, int maxPages, Clock clock) {
        this.reader = reader;
        this.maxSizeBytes = maxSizeBytes;
        this.maxPages = maxPages;
        this.clock = clock;
    }

    /**
     * Checks the file by its content and not by its name. Refuses a file with the first of these faults. It is too big.
     * It cannot be read as a PDF, or not in time. It needs a password or a certificate. Its owner forbids taking the
     * text. It has too many pages. None of its pages has text that can be read.
     */
    public CheckedFile check(Path file) {
        long size = sizeOf(file);
        if (size > maxSizeBytes) {
            throw new RefusalException(ErrorCode.FILE_TOO_LARGE);
        }
        PdfInspection inspection = inspect(file);
        if (inspection.pageCount() > maxPages) {
            throw new RefusalException(ErrorCode.TOO_MANY_PAGES);
        }
        if (!inspection.hasText()) {
            throw new RefusalException(ErrorCode.NO_TEXT_LAYER);
        }
        return new CheckedFile((int) size, inspection.pageCount());
    }

    private PdfInspection inspect(Path file) {
        Instant end = clock.instant().plus(LONGEST_CHECK);
        BooleanSupplier timeIsLeft = () -> clock.instant().isBefore(end);
        try {
            PdfInspection inspection = reader.inspect(file, maxPages, timeIsLeft);
            // The reader works on after its last look at the time.
            if (!timeIsLeft.getAsBoolean()) {
                throw new ReadingTimeExceededException();
            }
            return inspection;
        } catch (UnreadablePdfException | ReadingTimeExceededException e) {
            throw new RefusalException(ErrorCode.UNREADABLE_FILE);
        } catch (PasswordProtectedPdfException e) {
            throw new RefusalException(ErrorCode.PASSWORD_PROTECTED);
        } catch (ExtractionForbiddenException e) {
            throw new RefusalException(ErrorCode.EXTRACTION_NOT_ALLOWED);
        }
    }

    private static long sizeOf(Path file) {
        try {
            return Files.size(file);
        } catch (IOException e) {
            throw new UncheckedIOException("The uploaded file cannot be read from the disk", e);
        }
    }
}
