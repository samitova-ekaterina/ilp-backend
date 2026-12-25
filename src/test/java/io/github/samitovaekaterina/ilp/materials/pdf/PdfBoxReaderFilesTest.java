package io.github.samitovaekaterina.ilp.materials.pdf;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.changedPdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.image;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.nothing;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.orders;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pagesWithText;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.protection;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.text;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.together;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.Change;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSNull;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.filter.FilterFactory;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class PdfBoxReaderFilesTest extends PdfReadingTestBase {

    private static final COSName SELF = COSName.getPDFName("Self");

    // The quick check of an upload.

    @Test
    void aFileWithTextOnSomeOfItsPagesHasText() {
        assertThat(reader.inspect(pdf(folder, nothing(), nothing(), text("here")), 30, () -> true))
                .isEqualTo(new PdfInspection(3, true));
    }

    @Test
    void noTextIsLookedForInAFileWithTooManyPages() {
        // The reading of the first page would refuse the file.
        Path file = pdf(folder, orders("n ".repeat(1_000_001)), text("here"));

        assertThat(reader.inspect(file, 1, () -> true)).isEqualTo(new PdfInspection(2, false));
        assertThatThrownBy(() -> reader.inspect(file, 2, () -> true)).isInstanceOf(UnreadablePdfException.class);
    }

    @Test
    void theInspectionStopsAtTheFirstPageWithTextAndTheReadingGoesOn() {
        Path file = pdf(folder, text("here"), orders("n ".repeat(1_000_001)));

        assertThat(reader.inspect(file, 2, () -> true)).isEqualTo(new PdfInspection(2, true));
        assertThatThrownBy(() -> read(file)).isInstanceOf(UnreadablePdfException.class);
    }

    @Test
    void aFileThatIsNotThereIsAFailureOfTheServer() {
        Path gone = folder.resolve("gone.pdf");

        assertThatThrownBy(() -> reader.inspect(gone, 30, () -> true))
                .isInstanceOf(UncheckedIOException.class)
                .hasMessage("The PDF cannot be opened");
        assertThatThrownBy(() -> read(gone)).isInstanceOf(UncheckedIOException.class);
    }

    @Test
    void aDiskWithoutAPlaceForTheWorkingDataIsAFailureOfTheServer() throws IOException {
        Path file = pdf(folder, text("Lesson"));
        // A file in the place of the folder.
        Files.writeString(workingFolder(), "");

        assertThatThrownBy(() -> reader.inspect(file, 30, () -> true))
                .isInstanceOf(UncheckedIOException.class)
                .hasMessage("The working data of a PDF has no place on the disk");
    }

    @Test
    void thePagesAreCountedAndNotTakenFromTheNumberNamedInTheFile() {
        Path file = changedPdf(
                folder, document -> document.getPages().getCOSObject().setInt(COSName.COUNT, 1), pagesWithText(3));

        assertThat(reader.inspect(file, 30, () -> true).pageCount()).isEqualTo(3);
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
        assertThat(reader.inspect(most, 30, () -> true).pageCount()).isEqualTo(1);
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

    @Test
    void aPartDrawnManyTimesCountsEachTime() {
        Path twice = changedPdf(folder, formOfSpaces(20_000_000), orders("/Self Do ".repeat(2)));
        Path thrice = changedPdf(folder, formOfSpaces(20_000_000), orders("/Self Do ".repeat(3)));

        assertThat(reader.inspect(twice, 30, () -> true).pageCount()).isEqualTo(1);
        assertRefused(thrice, UnreadablePdfException.class);
    }

    @Test
    void eachPageHasTheWholeMeasureForItself() {
        Path file = pdf(
                folder,
                orders(" ".repeat(30_000_000)),
                orders(" ".repeat(30_000_000)),
                text("n".repeat(100_000)),
                text("n".repeat(100_000)));

        assertThat(read(file).pagesWithoutText()).containsExactly(1, 2);
    }

    @Test
    void aGroupWithItsOwnTransparencyCountsToo() {
        Path group = changedPdf(
                folder,
                document -> {
                    formOfSpaces(30_000_000).of(document);
                    COSStream form = (COSStream)
                            document.getPage(0).getResources().getXObject(SELF).getCOSObject();
                    COSDictionary kind = new COSDictionary();
                    kind.setItem(COSName.S, COSName.TRANSPARENCY);
                    form.setItem(COSName.GROUP, kind);
                },
                orders("/Self Do /Self Do"));

        assertRefused(group, UnreadablePdfException.class);
    }

    @Test
    void aPageMayHaveAHundredThousandLettersAndNotOneMore() {
        Path most = pdf(folder, text("n".repeat(100_000)));
        Path tooMany = pdf(folder, text("n".repeat(100_001)));

        assertThat(reader.inspect(most, 30, () -> true).hasText()).isTrue();
        assertRefused(tooMany, UnreadablePdfException.class);
    }

    @Test
    void ordersPackedTwiceAreMeasuredWithoutKeepingThemWhole() {
        // As one piece it would take more memory than the tests have.
        assertRefused(changedPdf(folder, contentsPackedAsLettersToo(3_000), nothing()), UnreadablePdfException.class);
        assertThat(reader.inspect(changedPdf(folder, contentsPackedAsLettersToo(1), nothing()), 30, () -> true)
                        .pageCount())
                .isEqualTo(1);
    }

    @Test
    void aStepOfTheUnpackingThatNeverEndsIsStoppedAtTheMeasure() {
        // The first step alone would fill the memory, though nothing of it is a second packing.
        Change squeezedOnce =
                contentsPackedAs(squeezedMillionsOfSpaces(3_000), COSName.FLATE_DECODE, COSName.FLATE_DECODE);

        assertRefused(changedPdf(folder, squeezedOnce, nothing()), UnreadablePdfException.class);
    }

    @Test
    void ordersWithoutAPackingCountToo() {
        byte[] half = " ".repeat(30_000_000).getBytes(StandardCharsets.US_ASCII);
        Change one = document -> document.getPage(0).setContents(plain(half));
        Change two = document -> document.getPage(0).setContents(List.of(plain(half), plain(half)));

        assertThat(reader.inspect(changedPdf(folder, one, nothing()), 30, () -> true)
                        .pageCount())
                .isEqualTo(1);
        assertRefused(changedPdf(folder, two, nothing()), UnreadablePdfException.class);
    }

    private static PDStream plain(byte[] orders) throws IOException {
        COSStream contents = new COSStream();
        try (OutputStream bytes = contents.createRawOutputStream()) {
            bytes.write(orders);
        }
        return new PDStream(contents);
    }

    @Test
    void everyStepOfTheUnpackingCounts() {
        // The second packing only copies, and a file may name it as many times as it likes.
        Change twoSteps = contentsPackedAs(squeezedMillionsOfSpaces(20), COSName.FLATE_DECODE, COSName.CRYPT);
        Change threeSteps =
                contentsPackedAs(squeezedMillionsOfSpaces(20), COSName.FLATE_DECODE, COSName.CRYPT, COSName.CRYPT);

        assertThat(reader.inspect(changedPdf(folder, twoSteps, nothing()), 30, () -> true)
                        .pageCount())
                .isEqualTo(1);
        assertRefused(changedPdf(folder, threeSteps, nothing()), UnreadablePdfException.class);
    }

    @Test
    void thePartsOfOnePageAreMeasuredTogether() {
        Change twoParts = document -> {
            List<PDStream> parts = new ArrayList<>();
            for (int part = 0; part < 2; part++) {
                parts.add(new PDStream(
                        document,
                        new ByteArrayInputStream(" ".repeat(30_000_000).getBytes(StandardCharsets.US_ASCII)),
                        COSName.FLATE_DECODE));
            }
            document.getPage(0).setContents(parts);
        };

        assertRefused(changedPdf(folder, twoParts, nothing()), UnreadablePdfException.class);
    }

    @ParameterizedTest
    @MethodSource
    void ordersInEveryPackingAreRead(byte[] packed, COSName packing) {
        Path file = changedPdf(folder, contentsPackedAs(packed, packing), text("instead"));

        // Two rectangles say that the orders came out whole.
        assertThat(read(file).pages().getFirst().filledRectangles()).hasSize(2);
    }

    private static Stream<Arguments> ordersInEveryPackingAreRead() throws IOException {
        byte[] orders = "0 0 9 9 re f 20 20 9 9 re f ".getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream asLetters = new ByteArrayOutputStream();
        FilterFactory.INSTANCE
                .getFilter(COSName.ASCII85_DECODE)
                .encode(new ByteArrayInputStream(orders), asLetters, new COSDictionary(), 0);
        ByteArrayOutputStream byWords = new ByteArrayOutputStream();
        FilterFactory.INSTANCE
                .getFilter(COSName.LZW_DECODE)
                .encode(new ByteArrayInputStream(orders), byWords, new COSDictionary(), 0);
        // One run: its length less one, the bytes as they are, the mark of the end.
        ByteArrayOutputStream byRuns = new ByteArrayOutputStream();
        byRuns.write(orders.length - 1);
        byRuns.write(orders);
        byRuns.write(128);
        byte[] asNumbers = (HexFormat.of().formatHex(orders) + ">").getBytes(StandardCharsets.US_ASCII);
        return Stream.of(
                Arguments.of(squeezed(orders), COSName.FLATE_DECODE),
                Arguments.of(squeezed(orders), COSName.FLATE_DECODE_ABBREVIATION),
                Arguments.of(byWords.toByteArray(), COSName.LZW_DECODE),
                Arguments.of(byWords.toByteArray(), COSName.LZW_DECODE_ABBREVIATION),
                Arguments.of(asLetters.toByteArray(), COSName.ASCII85_DECODE),
                Arguments.of(asLetters.toByteArray(), COSName.ASCII85_DECODE_ABBREVIATION),
                Arguments.of(asNumbers, COSName.ASCII_HEX_DECODE),
                Arguments.of(asNumbers, COSName.ASCII_HEX_DECODE_ABBREVIATION),
                Arguments.of(byRuns.toByteArray(), COSName.RUN_LENGTH_DECODE),
                Arguments.of(byRuns.toByteArray(), COSName.RUN_LENGTH_DECODE_ABBREVIATION),
                Arguments.of(orders, COSName.CRYPT));
    }

    private static byte[] squeezed(byte[] content) throws IOException {
        ByteArrayOutputStream squeezed = new ByteArrayOutputStream();
        try (OutputStream bytes = new DeflaterOutputStream(squeezed)) {
            bytes.write(content);
        }
        return squeezed.toByteArray();
    }

    // One squeezed million, repeated: the whole would not fit into the memory, and squeezing it would take long.
    private static byte[] squeezedMillionsOfSpaces(int millions) {
        ByteArrayOutputStream squeezed = new ByteArrayOutputStream();
        squeezed.writeBytes(new byte[] {0x78, (byte) 0x9C});
        try (Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION, true)) {
            deflater.setInput(" ".repeat(1_000_000).getBytes(StandardCharsets.US_ASCII));
            byte[] million = new byte[10_000];
            int length = deflater.deflate(million, 0, million.length, Deflater.FULL_FLUSH);
            for (int written = 0; written < millions; written++) {
                squeezed.write(million, 0, length);
            }
        }
        // An empty last piece: here the squeezed bytes end.
        squeezed.writeBytes(new byte[] {0x03, 0x00});
        return squeezed.toByteArray();
    }

    private static Change contentsPackedAs(byte[] packed, COSName... packings) {
        return document -> {
            COSStream contents = new COSStream();
            try (OutputStream bytes = contents.createRawOutputStream()) {
                bytes.write(packed);
            }
            COSArray steps = new COSArray();
            List.of(packings).forEach(steps::add);
            contents.setItem(COSName.FILTER, steps.size() == 1 ? steps.get(0) : steps);
            document.getPage(0).setContents(new PDStream(contents));
        };
    }

    @Test
    void whatIsNotAPartOfTheContentsIsPassedOver() {
        Path file = changedPdf(
                folder,
                document -> {
                    COSDictionary page = document.getPage(0).getCOSObject();
                    COSArray parts = new COSArray();
                    parts.add(COSNull.NULL);
                    parts.add(page.getItem(COSName.CONTENTS));
                    parts.add(new COSDictionary());
                    page.setItem(COSName.CONTENTS, parts);
                },
                text("Lesson"));

        assertThat(textsOf(read(file).pages().getFirst())).containsExactly("Lesson");
        assertThat(reader.inspect(changedPdf(folder, this::takeTheContentsAway, text("Lesson")), 30, () -> true))
                .isEqualTo(new PdfInspection(1, false));
    }

    private void takeTheContentsAway(PDDocument document) {
        document.getPage(0).getCOSObject().removeItem(COSName.CONTENTS);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aPartPackedAsAPictureIsPassedOverAndTheRestOfThePageIsRead(boolean withItsOwnTransparency) {
        Path file = changedPdf(
                folder,
                document -> {
                    formOfSpaces(10).of(document);
                    COSStream form = (COSStream)
                            document.getPage(0).getResources().getXObject(SELF).getCOSObject();
                    form.setItem(COSName.FILTER, COSName.DCT_DECODE);
                    if (withItsOwnTransparency) {
                        COSDictionary kind = new COSDictionary();
                        kind.setItem(COSName.S, COSName.TRANSPARENCY);
                        form.setItem(COSName.GROUP, kind);
                    }
                },
                together(orders("/Self Do"), text("Lesson")));

        assertThat(textsOf(read(file).pages().getFirst())).containsExactly("Lesson");
    }

    @Test
    void ordersPackedAsAPictureAreUnreadable() {
        Path file = changedPdf(
                folder,
                document -> document.getPage(0)
                        .getContentStreams()
                        .next()
                        .getCOSObject()
                        .setItem(COSName.FILTER, COSName.DCT_DECODE),
                text("Lesson"));

        assertThatThrownBy(() -> reader.inspect(file, 30, () -> true))
                .isInstanceOf(UnreadablePdfException.class)
                .hasMessage("The PDF cannot be read: the orders of a page are not packed as orders");
    }

    private static Change formOfSpaces(int size) {
        return document -> {
            PDFormXObject form = new PDFormXObject(document);
            form.setBBox(new PDRectangle(0, 0, 10, 10));
            try (OutputStream bytes = form.getStream().createOutputStream(COSName.FLATE_DECODE)) {
                bytes.write(" ".repeat(size).getBytes(StandardCharsets.US_ASCII));
            }
            document.getPage(0).getResources().put(SELF, form);
        };
    }

    // First squeezed, then written with letters: the library has to keep what comes out of the first step.
    private static Change contentsPackedAsLettersToo(int millions) {
        byte[] letters = (HexFormat.of().formatHex(squeezedMillionsOfSpaces(millions)) + ">")
                .getBytes(StandardCharsets.US_ASCII);
        return contentsPackedAs(letters, COSName.ASCII_HEX_DECODE, COSName.FLATE_DECODE);
    }

    private static void formThatDrawsItselfTwice(PDDocument document) throws IOException {
        PDFormXObject form = new PDFormXObject(document);
        form.setBBox(new PDRectangle(0, 0, 10, 10));
        form.setResources(new PDResources());
        form.getResources().put(SELF, form);
        try (OutputStream bytes = form.getStream().createOutputStream()) {
            bytes.write("/Self Do /Self Do".getBytes(StandardCharsets.US_ASCII));
        }
        document.getPage(0).getResources().put(SELF, form);
    }

    @Test
    void aFileWhosePagesLieInGroupsWithoutEndIsUnreadable() throws IOException, InterruptedException {
        // Each group holds only the next one, so the library goes as deep as there are groups.
        StringBuilder orders = new StringBuilder("%PDF-1.7\n1 0 obj <</Type /Catalog /Pages 2 0 R>> endobj\n");
        for (int group = 2; group < 8_000; group++) {
            orders.append("%d 0 obj <</Type /Pages /Kids [%d 0 R] /Count 1>> endobj%n".formatted(group, group + 1));
        }
        orders.append("8000 0 obj <</Type /Page>> endobj\ntrailer <</Root 1 0 R>>\n%%EOF\n");
        Path file = Files.writeString(folder.resolve("deep.pdf"), orders);

        // A small stack of its own: how much another one holds depends on the system.
        List<PdfException> refusals = new ArrayList<>();
        Thread reading = new Thread(
                null,
                () -> {
                    try {
                        reader.inspect(file, 30, () -> true);
                    } catch (PdfException e) {
                        refusals.add(e);
                    }
                },
                "reading with a small stack",
                512 * 1024L);
        reading.start();
        reading.join();

        assertThat(refusals)
                .singleElement()
                .satisfies(refusal -> assertThat(refusal)
                        .isInstanceOf(UnreadablePdfException.class)
                        .hasMessage("The PDF cannot be read: java.lang.StackOverflowError"));
    }

    @Test
    void aFileTheLibraryLeavesOpenAfterAFailureIsClosed() throws IOException {
        // The file says that it is protected and does not say how: the library fails before it closes the file.
        Path file = Files.writeString(folder.resolve("protected.pdf"), """
                %PDF-1.7
                1 0 obj
                <</Type/Catalog/Pages 2 0 R>>
                endobj
                2 0 obj
                <</Type/Pages/Kids[3 0 R]/Count 1>>
                endobj
                3 0 obj
                <</Type/Page/Parent 2 0 R/MediaBox[0 0 9 9]>>
                endobj
                xref
                0 4
                0000000000 65535 f\s
                0000000009 00000 n\s
                0000000054 00000 n\s
                0000000105 00000 n\s
                trailer
                <</Size 4 /Root 1 0 R /Encrypt<</Filter/Standard/V 2/R 3/Length 128/P -4>>/ID[<00><00>]>>
                startxref
                166
                %%EOF
                """);

        assertRefused(file, UnreadablePdfException.class);

        assertThat(isHeldOpen(file)).isFalse();
        assertThat(temporaryFilesOfTheLibrary()).isEmpty();
        // Another system lets no one delete a file that is held open.
        Files.delete(file);
    }

    private static boolean isHeldOpen(Path file) throws IOException {
        Path heldByThisProcess = Path.of("/proc/self/fd");
        if (!Files.isDirectory(heldByThisProcess)) {
            return false;
        }
        Path real = file.toRealPath();
        try (Stream<Path> held = Files.list(heldByThisProcess)) {
            return held.anyMatch(one -> {
                try {
                    return Files.readSymbolicLink(one).equals(real);
                } catch (IOException e) {
                    return false;
                }
            });
        }
    }

    @Test
    void aFailureOfTheLibraryIsNamedByItsKindAndNotByItsWords() throws IOException {
        Path file = Files.writeString(folder.resolve("lesson.pdf"), "secret words of the user");

        assertThatThrownBy(() -> reader.inspect(file, 30, () -> true))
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

        assertThat(reader.inspect(file, 30, () -> true)).isEqualTo(new PdfInspection(1, true));
        assertThat(textsOf(read(file).pages().getFirst())).containsExactly("Lesson");
    }

    // The end of the time and what is left behind.

    @Test
    void theTimeIsAskedAtEveryPartOfTheFileAtEveryOrderAndAfterEveryPage() {
        AtomicInteger asked = new AtomicInteger();

        reader.read(pdf(folder, orders("0 0 5 5 re f"), orders("n")), () -> {
            asked.incrementAndGet();
            return true;
        });

        // The file has four parts: its objects, their places and the orders of two pages. The orders of a page are gone
        // through twice, for its text and for its drawings.
        assertThat(asked).hasValue(4 + 2 * 2 + 1 + 2 + 1);
    }

    @Test
    void theTimeIsAskedAtEveryLetter() {
        AtomicInteger one = new AtomicInteger();
        AtomicInteger three = new AtomicInteger();

        reader.inspect(pdf(folder, text("a")), 30, () -> one.incrementAndGet() > 0);
        reader.inspect(pdf(folder, text("abc")), 30, () -> three.incrementAndGet() > 0);

        assertThat(three).hasValue(one.get() + 2);
    }

    // At the first part of the file, on the first page, after it, on the second page and after the last one.
    @ParameterizedTest
    @ValueSource(ints = {1, 4, 6, 8, 10, 12})
    void theReadingStopsWhereTheTimeIsOver(int answers) {
        AtomicInteger asked = new AtomicInteger();
        Path file = pdf(folder, orders("0 0 5 5 re f"), orders("n"));

        assertThatThrownBy(() -> reader.read(file, () -> asked.incrementAndGet() < answers))
                .isInstanceOf(ReadingTimeExceededException.class);

        assertThat(asked).hasValue(answers);
    }

    @Test
    void theWorkingDataLiesInTheGivenFolderOnlyWhileAFileIsRead() {
        // What the library takes out of the protection it keeps outside the memory.
        Path file = changedPdf(folder, protection("", new AccessPermission()), text("Lesson"));
        List<Path> during = new ArrayList<>();

        reader.read(file, () -> {
            during.addAll(temporaryFilesOfTheLibrary());
            return true;
        });

        assertThat(during).isNotEmpty();
        assertThat(temporaryFilesOfTheLibrary()).isEmpty();
    }

    @Test
    void noTemporaryFileIsLeftAfterAReadingOrARefusal() throws IOException {
        Path good = pdf(folder, text("Lesson"), image(10, 10, 50, 50));
        Path locked = changedPdf(folder, protection("open me", new AccessPermission()), text("Lesson"));
        Path broken = Files.writeString(folder.resolve("broken.pdf"), "not a PDF");

        read(good);
        reader.inspect(good, 30, () -> true);
        assertRefused(locked, PasswordProtectedPdfException.class);
        assertRefused(broken, UnreadablePdfException.class);
        assertThatThrownBy(() -> reader.read(good, () -> false)).isInstanceOf(ReadingTimeExceededException.class);

        assertThat(temporaryFilesOfTheLibrary()).isEmpty();
        Files.delete(good);
    }

    // The folder of this reader alone: other programs of the computer may work with the library too.
    private List<Path> temporaryFilesOfTheLibrary() {
        try (Stream<Path> files = Files.list(workingFolder())) {
            return files.toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
