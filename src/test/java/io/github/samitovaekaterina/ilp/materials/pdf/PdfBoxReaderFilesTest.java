package io.github.samitovaekaterina.ilp.materials.pdf;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.changedPdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.image;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.nothing;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.orders;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pagesWithText;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.protection;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class PdfBoxReaderFilesTest extends PdfReadingTestBase {

    // The quick check of an upload.

    @Test
    void aFileWithTextOnSomeOfItsPagesHasText() {
        assertThat(reader.inspect(pdf(folder, nothing(), nothing(), text("here")), 30))
                .isEqualTo(new PdfInspection(3, true));
    }

    @Test
    void textIsLookedForOnlyOnTheFirstPages() {
        Path file = pdf(folder, nothing(), nothing(), text("here"));

        assertThat(reader.inspect(file, 2)).isEqualTo(new PdfInspection(3, false));
        assertThat(reader.inspect(file, 3)).isEqualTo(new PdfInspection(3, true));
    }

    @Test
    void thePagesAreCountedAndNotTakenFromTheNumberNamedInTheFile() {
        Path file = changedPdf(
                folder, document -> document.getPages().getCOSObject().setInt(COSName.COUNT, 1), pagesWithText(3));

        assertThat(reader.inspect(file, 30).pageCount()).isEqualTo(3);
        assertThat(read(file).pages()).hasSize(3);
    }

    // Files that cannot be used.

    @ParameterizedTest
    @MethodSource("notAPdf")
    void whatIsNotAWholePdfIsUnreadable(byte[] content) throws IOException {
        Path file = Files.write(folder.resolve("lesson.pdf"), content);

        assertRefused(file, UnreadablePdfException.class);
    }

    private static Stream<byte[]> notAPdf(@TempDir Path built) throws IOException {
        byte[] whole = Files.readAllBytes(pdf(built, text("Lesson")));
        return Stream.of(
                new byte[0],
                "Just a text, though its name ends like a PDF.".getBytes(StandardCharsets.UTF_8),
                "%PDF-1.7".getBytes(StandardCharsets.US_ASCII),
                Arrays.copyOf(whole, whole.length / 2));
    }

    @Test
    void aPdfWithoutPagesIsUnreadable() {
        assertRefused(pdf(folder), UnreadablePdfException.class);
    }

    @Test
    void aPageThatRepeatsItselfWithoutEndIsUnreadable() {
        Path file = changedPdf(folder, PdfBoxReaderFilesTest::formThatDrawsItselfTwice, orders("/Self Do"));

        assertRefused(file, UnreadablePdfException.class);
    }

    @Test
    void aPageMayHaveAMillionOrdersAndNotOneMore() {
        Path most = pdf(folder, orders("n ".repeat(1_000_000)));
        Path tooMany = pdf(folder, orders("n ".repeat(1_000_001)));

        assertThat(read(most).pages()).hasSize(1);
        assertThat(reader.inspect(most, 30).pageCount()).isEqualTo(1);
        assertRefused(tooMany, UnreadablePdfException.class);
    }

    @Test
    void aPageMayUnpackIntoFiftyMillionBytesAndNotOneMore() {
        // The text of the orders is written with a line end of its own.
        Path most = pdf(folder, orders(" ".repeat(50_000_000 - 1)));
        Path tooMany = pdf(folder, orders(" ".repeat(50_000_000)));

        assertThat(read(most).pages()).hasSize(1);
        assertRefused(tooMany, UnreadablePdfException.class);
    }

    private static void formThatDrawsItselfTwice(PDDocument document) throws IOException {
        PDFormXObject form = new PDFormXObject(document);
        form.setBBox(new PDRectangle(0, 0, 10, 10));
        form.setResources(new PDResources());
        form.getResources().put(COSName.getPDFName("Self"), form);
        try (OutputStream bytes = form.getStream().createOutputStream()) {
            bytes.write("/Self Do /Self Do".getBytes(StandardCharsets.US_ASCII));
        }
        document.getPage(0).getResources().put(COSName.getPDFName("Self"), form);
    }

    @Test
    void aFailureOfTheLibraryIsNamedByItsKindAndNotByItsWords() throws IOException {
        Path file = Files.writeString(folder.resolve("lesson.pdf"), "secret words of the user");

        assertThatThrownBy(() -> reader.inspect(file, 30))
                .isInstanceOf(UnreadablePdfException.class)
                .hasMessage("The PDF cannot be read: java.io.IOException")
                .hasNoCause();
    }

    @Test
    void aFileUnderAPasswordIsRefusedAsSuch() {
        Path file = changedPdf(folder, protection("open me", new AccessPermission()), text("Lesson"));

        assertRefused(file, PasswordProtectedPdfException.class);
    }

    @Test
    void aFileWhoseOwnerForbidsToTakeTheTextIsRefusedAsSuch() {
        AccessPermission rights = new AccessPermission();
        rights.setCanExtractContent(false);

        assertRefused(changedPdf(folder, protection("", rights), text("Lesson")), ExtractionForbiddenException.class);
    }

    @Test
    void aProtectedFileThatLetsTheTextBeTakenIsRead() {
        AccessPermission rights = new AccessPermission();
        rights.setCanPrint(false);
        Path file = changedPdf(folder, protection("", rights), text("Lesson"));

        assertThat(reader.inspect(file, 30)).isEqualTo(new PdfInspection(1, true));
        assertThat(textsOf(read(file).pages().getFirst())).containsExactly("Lesson");
    }

    // The end of the time and what is left behind.

    @Test
    void theTimeIsAskedAfterEveryPage() {
        AtomicInteger asked = new AtomicInteger();

        reader.read(pdf(folder, pagesWithText(3)), () -> {
            asked.incrementAndGet();
            return true;
        });

        assertThat(asked).hasValue(3);
    }

    @Test
    void theReadingStopsAtThePageAfterWhichTheTimeIsOver() {
        AtomicInteger asked = new AtomicInteger();
        Path file = pdf(folder, pagesWithText(3));

        assertThatThrownBy(() -> reader.read(file, () -> asked.incrementAndGet() < 2))
                .isInstanceOf(ReadingTimeExceededException.class);

        assertThat(asked).hasValue(2);
    }

    @Test
    void noTemporaryFileIsLeftAfterAReadingOrARefusal() throws IOException {
        Path good = pdf(folder, text("Lesson"), image(10, 10, 50, 50));
        Path locked = changedPdf(folder, protection("open me", new AccessPermission()), text("Lesson"));
        Path broken = Files.writeString(folder.resolve("broken.pdf"), "not a PDF");
        Set<String> before = temporaryFilesOfTheLibrary();

        read(good);
        reader.inspect(good, 30);
        assertRefused(locked, PasswordProtectedPdfException.class);
        assertRefused(broken, UnreadablePdfException.class);
        assertThatThrownBy(() -> reader.read(good, () -> false)).isInstanceOf(ReadingTimeExceededException.class);

        assertThat(temporaryFilesOfTheLibrary()).isEqualTo(before);
        Files.delete(good);
    }

    private static Set<String> temporaryFilesOfTheLibrary() throws IOException {
        try (Stream<Path> files = Files.list(new File(System.getProperty("java.io.tmpdir")).toPath())) {
            return files.map(file -> file.getFileName().toString())
                    .filter(name -> name.startsWith("PDFBox"))
                    .collect(Collectors.toSet());
        }
    }
}
