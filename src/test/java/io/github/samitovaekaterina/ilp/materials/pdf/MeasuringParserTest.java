package io.github.samitovaekaterina.ilp.materials.pdf;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.materials.pdf.MeasuringParser.Limits;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.zip.DeflaterOutputStream;
import org.apache.pdfbox.cos.COSName;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// The files are written by hand: no program makes such ones by mistake. A page holds the word "Lesson" when it is read.
class MeasuringParserTest extends PdfReadingTestBase {

    private static final String WORD = "BT /F 12 Tf 50 500 Td (Lesson) Tj ET ";

    private static final String PLAIN_FONT = "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica %s >>";

    private static final String USE_OF_THE_FONT = "BT /T 12 Tf ET ";

    // Much less than in the application, so the files are small: 30,000 bytes and about a thousand objects.
    private static final Limits LIMITS = new Limits(30_000, 100_000);

    @Override
    @BeforeEach
    void prepareTheReader() {
        reader = new PdfBoxReader(workingFolder().toString(), LIMITS);
    }

    private static String packed(String content) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DeflaterOutputStream squeezed = new DeflaterOutputStream(bytes)) {
            squeezed.write(content.getBytes(ISO_8859_1));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bytes.toString(ISO_8859_1);
    }

    private static String stream(String told, String content) {
        return "<< %s /Length %d >> stream\n%s\nendstream".formatted(told, content.length(), content);
    }

    private static String squeezed(String told, String content) {
        return stream(told + " /Filter /FlateDecode", packed(content));
    }

    // The objects of a file with one page: the fifth is its font, and the next ones are told by a test.
    private static List<String> page(String told, String orders, String font, String... more) {
        List<String> objects = new ArrayList<>(List.of(
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 400 600] /Contents 4 0 R /Resources"
                        + " << /Font << /F 5 0 R /T 6 0 R >> /XObject << /Fm 6 0 R >> >> " + told + " >>",
                squeezed("", orders),
                font));
        objects.addAll(List.of(more));
        return objects;
    }

    private static List<String> page(String orders) {
        return page("", orders, PLAIN_FONT.formatted(""));
    }

    private static String told(List<String> objects) {
        return IntStream.rangeClosed(1, objects.size())
                .mapToObj(number -> "%d 0 obj\n%s\nendobj\n".formatted(number, objects.get(number - 1)))
                .collect(Collectors.joining("", "%PDF-1.7\n", ""));
    }

    // With the places of its objects, and after them the rows and the words of the trailer told by a test.
    private Path file(List<String> objects, String rows, String trailer) throws IOException {
        String body = told(objects);
        StringBuilder whole =
                new StringBuilder(body).append("xref\n0 %d\n0000000000 65535 f \n".formatted(objects.size() + 1));
        for (int number = 1; number <= objects.size(); number++) {
            whole.append("%010d 00000 n \n".formatted(body.indexOf("\n%d 0 obj\n".formatted(number)) + 1));
        }
        whole.append(rows)
                .append("trailer\n<< /Root 1 0 R /Size %d %s >>\n".formatted(objects.size() + 1, trailer))
                .append("startxref\n%d\n%%%%EOF\n".formatted(body.length()));
        return saved(whole.toString());
    }

    private Path file(List<String> objects) throws IOException {
        return file(objects, "", "");
    }

    // The library finds the objects by itself.
    private Path fileWithoutPlaces(List<String> objects) throws IOException {
        return saved(told(objects) + "\ntrailer\n<< /Root 1 0 R >>\n%%EOF\n");
    }

    private Path saved(String whole) throws IOException {
        return Files.write(Files.createTempFile(folder, "file", ".pdf"), whole.getBytes(ISO_8859_1));
    }

    private void assertTold(Path file) {
        assertThat(textsOf(read(file).pages().getFirst())).containsExactly("Lesson");
        assertThat(reader.inspect(file, 30, () -> true).hasText()).isTrue();
    }

    private void assertTooLarge(Path file) {
        assertRefused(file, UnreadablePdfException.class);
    }

    private void assertTold(Path file, boolean isRead) {
        if (isRead) {
            assertTold(file);
        } else {
            assertTooLarge(file);
        }
    }

    // Each sign or number takes a place in the memory; the word itself takes 394 bytes.
    @ParameterizedTest
    @CsvSource({
        "[], 957, 958",
        "<>, 957, 958",
        "(), 957, 958",
        "/a, 957, 958",
        "'1 ', 3213, 3214",
        "'0 ', 3213, 3214",
        "'9 ', 3213, 3214",
        "'-1.5 ', 2316, 2317",
        "'+1 ', 2845, 2846",
        ".1, 2929, 2930",
        "'1.1 ', 2554, 2555",
        "+, 3320, 3321",
        "], 24901, 24902"
    })
    void theOrdersOfAPageMayNameAMillionObjects(String object, int most, int tooMany) throws IOException {
        assertTold(file(page(object.repeat(most) + " n " + WORD)));
        assertTooLarge(file(page(object.repeat(tooMany) + " n " + WORD)));
    }

    @Test
    void aSpaceTakesAPlaceToo() throws IOException {
        String lists = "[]".repeat(950);

        assertTold(file(page(lists + " ".repeat(806) + " n " + WORD)));
        assertTooLarge(file(page(lists + " ".repeat(807) + " n " + WORD)));
    }

    @Test
    void theOrdersOfAPageInSeveralPartsAreCountedTogether() throws IOException {
        List<String> objects = page("", WORD, PLAIN_FONT.formatted(""), squeezed("", "[]".repeat(600) + " n"));
        String onePage = objects.get(2);

        objects.set(2, onePage.replace("/Contents 4 0 R", "/Contents [4 0 R 6 0 R]"));
        assertTold(file(objects));

        objects.set(2, onePage.replace("/Contents 4 0 R", "/Contents [4 0 R 6 0 R 6 0 R]"));
        assertTooLarge(file(objects));
    }

    @Test
    void theListsOfADrawnPartAreForgottenAfterIt() throws IOException {
        String part = squeezed("/Type /XObject /Subtype /Form /BBox [0 0 400 600]", "[]".repeat(600) + " n");

        assertTold(file(page("", WORD + "/Fm Do /Fm Do", PLAIN_FONT.formatted(""), part)));
    }

    // The library reads the orders of the page one by one and those of the part as a whole.
    @ParameterizedTest
    @CsvSource({"9000, true", "11000, false"})
    void theBytesOfThePartsDrawnOnAPageAreCountedWithItsOwn(int size, boolean isRead) throws IOException {
        String part = squeezed("/Type /XObject /Subtype /Form /BBox [0 0 400 600]", " ".repeat(size));
        String orders = " ".repeat(size) + WORD + "/Fm Do /Fm Do";

        assertTold(file(page("", orders, PLAIN_FONT.formatted(""), part)), isRead);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/Group << /S /Transparency >>"})
    void theListsOfPartsOneInsideAnotherAreCountedTogether(String group) throws IOException {
        String outer = squeezed(
                "/Type /XObject /Subtype /Form /BBox [0 0 400 600] /Resources << /XObject << /In 7 0 R >> >> " + group,
                "/In " + "[]".repeat(600) + " Do");
        String inner = squeezed("/Type /XObject /Subtype /Form /BBox [0 0 400 600] " + group, "[]".repeat(600) + " n");

        assertTooLarge(file(page("", WORD + "/Fm Do", PLAIN_FONT.formatted(""), outer, inner)));
    }

    @ParameterizedTest
    @CsvSource({"[], 900, 1001", "'1 ', 3000, 3334"})
    void theObjectsOfAFileAreCounted(String object, int most, int tooMany) throws IOException {
        String read = object.repeat(most);
        String refused = object.repeat(tooMany);

        assertTold(file(page("/X [" + read + "]", WORD, PLAIN_FONT.formatted(""))));
        assertTooLarge(file(page("/X [" + refused + "]", WORD, PLAIN_FONT.formatted(""))));
    }

    // The name and its value.
    @ParameterizedTest
    @CsvSource({"600, true", "800, false"})
    void theNamesOfADictionaryAreCounted(int count, boolean isRead) throws IOException {
        String names = IntStream.range(0, count)
                .mapToObj(number -> "/a" + number + " 1")
                .collect(Collectors.joining());
        Path file = file(page("/X << " + names + " >>", WORD, PLAIN_FONT.formatted("")));

        assertTold(file, isRead);
    }

    @Test
    void thePlacesOfTheObjectsAreCounted() throws IOException {
        String row = "0000000009 00000 n \n";

        assertTold(file(page(WORD), "10 900\n" + row.repeat(900), ""));
        assertTooLarge(file(page(WORD), "10 1001\n" + row.repeat(1001), ""));
    }

    @Test
    void theObjectsOfADamagedFileAreCountedToo() throws IOException {
        List<String> most = page("/X [" + "[]".repeat(900) + "]", WORD, PLAIN_FONT.formatted(""));
        List<String> tooMany = page("/X [" + "[]".repeat(1_001) + "]", WORD, PLAIN_FONT.formatted(""));

        assertTold(fileWithoutPlaces(most));
        assertTooLarge(fileWithoutPlaces(tooMany));
    }

    // Such a part tells how its colours look, and the library opens it in another way.
    @ParameterizedTest
    @CsvSource({"30000, true", "30001, false"})
    void theColoursOfAPageAreMeasuredToo(int size, boolean isRead) throws IOException {
        List<String> objects = page(
                "",
                "/C cs 1 0 0 sc 10 10 20 20 re f",
                PLAIN_FONT.formatted(""),
                squeezed("/N 3 /Alternate /DeviceRGB", " ".repeat(size)));
        objects.set(
                2,
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 400 600] /Contents 4 0 R"
                        + " /Resources << /ColorSpace << /C [/ICCBased 6 0 R] >> >> >>");
        Path file = file(objects);

        if (isRead) {
            assertThat(read(file).pages().getFirst().filledRectangles()).hasSize(1);
        } else {
            assertThatThrownBy(() -> read(file)).isInstanceOf(UnreadablePdfException.class);
        }
    }

    // The objects of a file may be packed together.
    private static String packedTogether(String kind, String more) {
        String tree = "<< /Type /Pages /Kids [3 0 R] /Count 1 >> ";
        return squeezed(kind + " /N 2 /First 10", "2 0 9 %-3d ".formatted(tree.length()) + tree + more);
    }

    private static List<String> withATreePackedTogether(String kind, String more) {
        List<String> objects = page(WORD);
        objects.set(1, "null");
        objects.add(packedTogether(kind, more));
        return objects;
    }

    @ParameterizedTest
    @CsvSource({"[], 800, 1001", "' ', 29000, 30001"})
    void theObjectsPackedTogetherAreCounted(String object, int most, int tooMany) throws IOException {
        String read = "[" + object.repeat(most) + "]";
        String refused = "[" + object.repeat(tooMany) + "]";

        assertTold(withARowForThem("/Type /ObjStm", read));
        assertTooLarge(withARowForThem("/Type /ObjStm", refused));
    }

    @Test
    void theObjectsOfAPartThatHidesItsKindAreCountedToo() throws IOException {
        assertTold(withARowForThem("", "[" + "[]".repeat(800) + "]"));
        assertTooLarge(withARowForThem("", "[" + "[]".repeat(1_001) + "]"));
    }

    // The library would take the whole row before it reads the first byte. The word is no row, so its table is passed
    // by.
    @ParameterizedTest
    @CsvSource({
        "<< /Predictor 12 /Columns %d >>",
        "[<< /Predictor 12 /Columns %d >>]",
        "[null << /Predictor 12 /Columns %d >>]"
    })
    void aRowOfATableHasItsLimit(String told) throws IOException {
        PdfReader usual = new PdfBoxReader(workingFolder().toString());
        String signs = "\u0000".repeat(100);
        String filter = told.contains("null") ? "[/ASCIIHexDecode /FlateDecode]" : "/FlateDecode";
        String part = told.contains("null") ? inHexadecimal(packed(signs)) : packed(signs);
        String font = PLAIN_FONT.formatted("/ToUnicode 6 0 R");

        for (int columns : List.of(100_000, 100_001)) {
            String table = stream("/Filter " + filter + " /DecodeParms " + told.formatted(columns), part);
            Path file = file(page("", WORD, font, table));
            if (columns == 100_000) {
                assertThat(usual.inspect(file, 30, () -> true).hasText()).isTrue();
            } else {
                assertThatThrownBy(() -> usual.inspect(file, 30, () -> true))
                        .isInstanceOf(UnreadablePdfException.class);
            }
        }
    }

    // The library would count the row from all three numbers, and it takes the shorter name of the table first.
    @ParameterizedTest
    @CsvSource({
        "/DecodeParms << /Predictor 12 /Columns 0 /BitsPerComponent 0 >>, true",
        "/DecodeParms << /Predictor 12 /Columns 9 /BitsPerComponent 16 >>, true",
        "/DecodeParms << /Predictor 12 /Columns 9 /BitsPerComponent 17 >>, false",
        "/DecodeParms << /Predictor 12 /Columns 9 /BitsPerComponent -1 >>, false",
        "/DecodeParms << /Predictor 12 /Columns -1 >>, false",
        "/DecodeParms << /Predictor 12 /Columns 9 /Colors 0 >>, true",
        "/DecodeParms << /Predictor 12 /Columns 9 /Colors 32 >>, true",
        "/DecodeParms << /Predictor 12 /Columns 9 /Colors 33 >>, false",
        "/DecodeParms << /Predictor 12 /Columns 9 /Colors -1 >>, false",
        "/DP << /Predictor 12 /Columns 100001 >>, false",
        "/DecodeParms << /Predictor 12 /Columns 9 >> /DP << /Predictor 12 /Columns 100001 >>, false"
    })
    void aRowOfATableIsMeasuredByAllItsNumbers(String told, boolean isRead) throws IOException {
        String table = squeezed(told, "\u0000".repeat(100));

        // A row may be longer than all that the small limits allow.
        reader = new PdfBoxReader(workingFolder().toString());
        assertTold(file(page("", WORD, PLAIN_FONT.formatted("/ToUnicode 6 0 R"), table)), isRead);
    }

    @Test
    void theNamesOfAFileAreForgottenAfterIt() throws IOException {
        COSName before = COSName.getPDFName("NameOfAFile");

        assertTold(file(page("/NameOfAFile 1", WORD, PLAIN_FONT.formatted(""))));
        assertThat(COSName.getPDFName("NameOfAFile")).isNotSameAs(before);

        COSName again = COSName.getPDFName("NameOfAFile");
        assertThatThrownBy(() -> reader.inspect(saved("no file of this kind"), 30, () -> true))
                .isInstanceOf(UnreadablePdfException.class);
        assertThat(COSName.getPDFName("NameOfAFile")).isNotSameAs(again);
    }

    @Test
    void theNamesOfAPageAreForgottenAtTheNextOne() throws IOException {
        List<COSName> names = new ArrayList<>();
        Path file = pdf(folder, TestPdfs.orders("/NameOfAPage gs"), TestPdfs.orders("n"), TestPdfs.orders("n"));

        reader.read(file, () -> names.add(COSName.getPDFName("NameOfAPage")));

        assertThat(names.getLast()).isNotSameAs(names.get(2));
    }

    private static String inHexadecimal(String bytes) {
        return bytes.chars().mapToObj("%02x"::formatted).collect(Collectors.joining("", "", ">"));
    }

    // Such objects have their places in a part of its own: a kind, a place and a number in a row.
    private Path withARowForThem(String kind, String more) throws IOException {
        List<String> objects = withATreePackedTogether(kind, more);
        String body = told(objects);
        StringBuilder rows = new StringBuilder(row(0, 0));
        for (int number = 1; number <= objects.size(); number++) {
            rows.append(number == 2 ? row(2, 6) : row(1, body.indexOf("\n%d 0 obj\n".formatted(number)) + 1));
        }
        rows.append(row(1, body.length()));
        String table = squeezed("/Type /XRef /Size 8 /W [1 4 1] /Root 1 0 R", rows.toString());
        return saved(body + "7 0 obj\n" + table + "\nendobj\nstartxref\n" + body.length() + "\n%%EOF\n");
    }

    private static String row(int kind, int place) {
        return "" + (char) kind + (char) (place >>> 24) + (char) (place >>> 16 & 255) + (char) (place >>> 8 & 255)
                + (char) (place & 255) + (char) 0;
    }

    private static String font(int number) {
        return "<< /Type /Font /Subtype /TrueType /BaseFont /ABCDEF+X /FirstChar 32 /LastChar 32 /Widths [500]"
                + " /Encoding /WinAnsiEncoding /FontDescriptor << /Type /FontDescriptor /FontName /ABCDEF+X /Flags 32"
                + " /FontFile2 " + number + " 0 R >> >>";
    }

    // A broken font is replaced by another one, but its bytes are opened.
    @ParameterizedTest
    @CsvSource({"30000, true", "30001, false"})
    void aFontMayUnpackIntoFiftyMillionBytes(int size, boolean isRead) throws IOException {
        String font = squeezed("", " ".repeat(size));
        Path file = file(page("", WORD + USE_OF_THE_FONT, PLAIN_FONT.formatted(""), font(7), font));

        assertTold(file, isRead);
    }

    @Test
    void theFontsAreMeasuredTogetherForEachPage() throws IOException {
        String font = squeezed("", " ".repeat(25_000));
        String all = "/T 12 Tf /U 12 Tf";
        List<String> objects = page("", WORD, PLAIN_FONT.formatted(""), font, font, font(6), font(7));
        String onePage = objects.get(2).replace("/T 6 0 R", "/T 8 0 R /U 9 0 R");
        objects.set(2, onePage);
        assertTold(file(objects));

        objects.set(3, squeezed("", WORD + all));
        assertTooLarge(file(objects));

        objects.set(1, "<< /Type /Pages /Kids [3 0 R 10 0 R] /Count 2 >>");
        objects.set(3, squeezed("", WORD + "/T 12 Tf"));
        objects.add(onePage.replace("/Contents 4 0 R", "/Contents 11 0 R"));
        objects.add(squeezed("", WORD + "/U 12 Tf"));
        assertThat(read(file(objects)).pages()).hasSize(2);
    }

    @Test
    void whatAFontTellsOfItsSignsIsMeasuredToo() throws IOException {
        String signs = squeezed("", " ".repeat(30_001));

        assertTooLarge(file(page("", WORD, PLAIN_FONT.formatted("/ToUnicode 6 0 R"), signs)));
    }

    @Test
    void aFontPackedAsAPictureIsNotOpened() throws IOException {
        String picture = stream("/Filter /DCTDecode", "x");

        assertTold(file(page("", WORD + USE_OF_THE_FONT, PLAIN_FONT.formatted(""), font(7), picture)));
    }

    @Test
    void aFileLockedByACertificateNeedsAKeyLikeOneWithAPassword() throws IOException {
        String lock = "/Encrypt << /Filter /Adobe.PubSec /SubFilter /adbe.pkcs7.s4 /V 2 /R 3 /Length 128 /P -4"
                + " /Recipients [<00>] >> /ID [<00> <00>]";

        assertRefused(file(page(WORD), "", lock), PasswordProtectedPdfException.class);
    }

    @Test
    void theApplicationTakesAMillionObjects() throws IOException {
        PdfReader usual = new PdfBoxReader(workingFolder().toString());
        Path most = file(page("[]".repeat(961_534) + " n " + WORD));
        Path tooMany = file(page("[]".repeat(961_535) + " n " + WORD));

        assertThat(usual.inspect(most, 30, () -> true).hasText()).isTrue();
        assertThatThrownBy(() -> usual.inspect(tooMany, 30, () -> true)).isInstanceOf(UnreadablePdfException.class);
    }
}
