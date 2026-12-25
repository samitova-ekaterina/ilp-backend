package io.github.samitovaekaterina.ilp.materials.service;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.changedPdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.image;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.nothing;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pagesWithText;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.protection;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfBoxReader;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfDocument;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfInspection;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfReader;
import io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.Change;
import io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.Drawing;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UploadedFileCheckTest {

    private static final int MAX_PAGES = 30;

    private static final int PLENTY = 1_000_000;

    @TempDir
    private Path folder;

    private PdfReader reader;

    private final TestClock clock = new TestClock(Instant.EPOCH);

    @BeforeEach
    void prepareTheReader() {
        reader = new PdfBoxReader(folder.resolve("work").toString());
    }

    @Test
    void aSuitableFileIsToldByItsSizeAndItsPages() throws IOException {
        Path file = pdf(folder, text("Lesson"), nothing());

        assertThat(check(PLENTY).check(file)).isEqualTo(new CheckedFile((int) Files.size(file), 2));
    }

    @Test
    void aFileOfExactlyTheLargestSizeIsAccepted() throws IOException {
        Path file = pdf(folder, text("Lesson"));
        int size = (int) Files.size(file);

        assertThat(check(size).check(file).sizeBytes()).isEqualTo(size);
    }

    @Test
    void aFileLargerByOneByteIsRefusedAsTooLarge() throws IOException {
        Path file = pdf(folder, text("Lesson"));

        assertRefused(check((int) Files.size(file) - 1), file, ErrorCode.FILE_TOO_LARGE);
    }

    @Test
    void aFileThatIsNotAPdfIsRefusedWhateverItsName() throws IOException {
        Path file = Files.writeString(folder.resolve("lesson.pdf"), "Just a text.");

        assertRefused(check(PLENTY), file, ErrorCode.UNREADABLE_FILE);
    }

    @Test
    void aPdfIsAcceptedWhateverItsName() throws IOException {
        Path file = Files.move(pdf(folder, text("Lesson")), folder.resolve("lesson.txt"));

        assertThat(check(PLENTY).check(file).pageCount()).isEqualTo(1);
    }

    @Test
    void aDamagedPdfIsRefusedAsUnreadable() throws IOException {
        byte[] whole = Files.readAllBytes(pdf(folder, text("Lesson")));
        Path file = Files.write(folder.resolve("half.pdf"), Arrays.copyOf(whole, whole.length / 2));

        assertRefused(check(PLENTY), file, ErrorCode.UNREADABLE_FILE);
    }

    @Test
    void aFileUnderAPasswordIsRefusedAsProtected() {
        Path file = changedPdf(folder, protection("open me", new AccessPermission()), text("Lesson"));

        assertRefused(check(PLENTY), file, ErrorCode.PASSWORD_PROTECTED);
    }

    @Test
    void aFileWhoseOwnerForbidsTakingTheTextIsRefusedForThatReason() {
        Path file = changedPdf(folder, forbiddenToTakeTheText(), text("Lesson"));

        assertRefused(check(PLENTY), file, ErrorCode.EXTRACTION_NOT_ALLOWED);
    }

    @Test
    void thirtyPagesAreAcceptedAndThirtyOneAreNot() {
        assertThat(check(PLENTY).check(pdf(folder, pagesWithText(30))).pageCount())
                .isEqualTo(30);
        assertRefused(check(PLENTY), pdf(folder, pagesWithText(31)), ErrorCode.TOO_MANY_PAGES);
    }

    @Test
    void aFileWithoutTextOnAnyPageIsRefusedForThatReason() {
        Path file = pdf(folder, image(10, 10, 300, 400), nothing());

        assertRefused(check(PLENTY), file, ErrorCode.NO_TEXT_LAYER);
    }

    // Each file below has two faults: the answer names the one that is checked first.

    @Test
    void textIsLookedForOnNoMorePagesThanAFileMayHave() throws IOException {
        List<Integer> pagesToSearch = new ArrayList<>();
        PdfReader reader = new PdfReader() {
            @Override
            public PdfInspection inspect(Path file, int most, BooleanSupplier timeIsLeft) {
                pagesToSearch.add(most);
                return new PdfInspection(1, true);
            }

            @Override
            public PdfDocument read(Path file, BooleanSupplier timeIsLeft) {
                throw new AssertionError("The check reads no whole document");
            }
        };

        new UploadedFileCheck(reader, 100, 7, clock).check(Files.writeString(folder.resolve("lesson.pdf"), "a PDF"));

        assertThat(pagesToSearch).containsExactly(7);
    }

    @Test
    void theSizeIsCheckedBeforeTheFileIsOpened() throws IOException {
        Path file = Files.writeString(folder.resolve("lesson.pdf"), "Just a text.");

        assertRefused(check(5), file, ErrorCode.FILE_TOO_LARGE);
    }

    @Test
    void theRightIsCheckedBeforeThePages() {
        Path file = changedPdf(folder, forbiddenToTakeTheText(), pagesWithText(31));

        assertRefused(check(PLENTY), file, ErrorCode.EXTRACTION_NOT_ALLOWED);
    }

    @Test
    void thePagesAreCheckedBeforeTheText() {
        Path file = pdf(folder, Collections.nCopies(31, nothing()).toArray(Drawing[]::new));

        assertRefused(check(PLENTY), file, ErrorCode.TOO_MANY_PAGES);
    }

    @Test
    void aFileThatIsNotOnTheDiskIsAFailureOfTheServerAndNotARefusal() {
        Path missing = folder.resolve("missing.pdf");

        assertThatThrownBy(() -> check(PLENTY).check(missing)).isInstanceOf(UncheckedIOException.class);
    }

    @Test
    void aFileThatIsGoneAfterItsSizeIsToldIsAFailureOfTheServerToo() {
        Path file = pdf(folder, text("Lesson"));
        PdfReader late = new PdfReader() {
            @Override
            public PdfInspection inspect(Path lesson, int mostPages, BooleanSupplier timeIsLeft) {
                try {
                    Files.delete(lesson);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return reader.inspect(lesson, mostPages, timeIsLeft);
            }

            @Override
            public PdfDocument read(Path lesson, BooleanSupplier timeIsLeft) {
                throw new AssertionError("The check does not read the whole file");
            }
        };

        assertThatThrownBy(() -> new UploadedFileCheck(late, PLENTY, MAX_PAGES, clock).check(file))
                .isInstanceOf(UncheckedIOException.class);
    }

    // A file made to hold the server is stopped and refused like any other that cannot be read.
    @Test
    void theCheckTakesHalfAMinuteAtMost() {
        Path file = pdf(folder, text("Lesson"));
        Duration[] took = {Duration.ofSeconds(30).minusNanos(1)};
        UploadedFileCheck check = checkThatTakes(took, Duration.ZERO);

        assertThat(check.check(file).pageCount()).isEqualTo(1);

        took[0] = Duration.ofSeconds(30);
        assertRefused(check, file, ErrorCode.UNREADABLE_FILE);
    }

    // The reader does not look at the time after its last order, whatever it has found.
    @Test
    void anAnswerThatComesTooLateIsNotTaken() {
        Path withText = pdf(folder, text("Lesson"));
        Path withoutText = pdf(folder, nothing());
        Path tooLong = pdf(folder, pagesWithText(MAX_PAGES + 1));
        Duration[] took = {Duration.ofSeconds(1)};
        UploadedFileCheck inTime = checkThatTakes(took, Duration.ofSeconds(29).minusNanos(1));

        assertThat(inTime.check(withText).pageCount()).isEqualTo(1);
        assertRefused(inTime, withoutText, ErrorCode.NO_TEXT_LAYER);
        assertRefused(inTime, tooLong, ErrorCode.TOO_MANY_PAGES);

        UploadedFileCheck late = checkThatTakes(took, Duration.ofSeconds(29));
        assertRefused(late, withText, ErrorCode.UNREADABLE_FILE);
        assertRefused(late, withoutText, ErrorCode.UNREADABLE_FILE);
        assertRefused(late, tooLong, ErrorCode.UNREADABLE_FILE);
    }

    // The time goes on before the first look of the reader at it and after the last one.
    private UploadedFileCheck checkThatTakes(Duration[] before, Duration after) {
        PdfReader slow = new PdfReader() {
            @Override
            public PdfInspection inspect(Path lesson, int mostPages, BooleanSupplier timeIsLeft) {
                assertThat(timeIsLeft.getAsBoolean()).isTrue();
                clock.advance(before[0]);
                PdfInspection inspection = reader.inspect(lesson, mostPages, timeIsLeft);
                clock.advance(after);
                return inspection;
            }

            @Override
            public PdfDocument read(Path lesson, BooleanSupplier timeIsLeft) {
                throw new AssertionError("The check does not read the whole file");
            }
        };
        return new UploadedFileCheck(slow, PLENTY, MAX_PAGES, clock);
    }

    private UploadedFileCheck check(int maxSizeBytes) {
        return new UploadedFileCheck(reader, maxSizeBytes, MAX_PAGES, clock);
    }

    private static Change forbiddenToTakeTheText() {
        AccessPermission rights = new AccessPermission();
        rights.setCanExtractContent(false);
        return protection("", rights);
    }

    private static void assertRefused(UploadedFileCheck check, Path file, ErrorCode reason) {
        assertThatThrownBy(() -> check.check(file))
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(reason));
    }
}
