package io.github.samitovaekaterina.ilp.materials.pdf;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.changedPdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.link;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.orders;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// The files are written by hand: the first layer is seen, and the second one, with the answers, is not.
class PdfBoxReaderLayersTest extends PdfReadingTestBase {

    private static final String USUAL = "/OFF [11 0 R]";

    // Every rectangle has a width of its own; the pictures are as wide as the rectangles beside them.
    private static final String FIGURE = " %1$d 20 re f q %1$d 0 0 20 300 300 cm /Im Do Q ";

    private Path file(String settings, String contents, String form) throws Exception {
        return file(settings, contents, form, "");
    }

    private Path file(String settings, String contents, String form, String rule) throws Exception {
        String[] objects = {
            "<< /Type /Catalog /Pages 2 0 R /OCProperties << /OCGs [10 0 R 11 0 R 12 0 R] /D << " + settings
                    + " >> >> >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 800] /Contents 4 0 R /Resources 5 0 R >>",
            stream("", contents),
            "<< /Properties << /On 10 0 R /Off 11 0 R /Print 12 0 R /Rule 13 0 R /Bare 14 0 R /Endless 15 0 R >> /Font << /F << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> >> /XObject << /Im 6 0 R /ImOff 7 0 R /Fm 8 0 R"
                    + " /FmOff 9 0 R /Gr 47 0 R /GrOff 48 0 R /Picture 49 0 R /FmNamed 50 0 R >> >>",
            stream(
                    "/Type /XObject /Subtype /Image /Width 1 /Height 1 /BitsPerComponent 8 /ColorSpace /DeviceGray",
                    "x"),
            stream(
                    "/Type /XObject /Subtype /Image /Width 1 /Height 1 /BitsPerComponent 8 /ColorSpace /DeviceGray"
                            + " /OC 11 0 R",
                    "x"),
            stream("/Type /XObject /Subtype /Form /BBox [0 0 600 800] /Resources 5 0 R", form),
            stream("/Type /XObject /Subtype /Form /BBox [0 0 600 800] /Resources 5 0 R /OC 11 0 R", form),
            "<< /Type /OCG /Name (Exercises) >>",
            "<< /Type /OCG /Name (Answers) >>",
            "<< /Type /OCG /Name (Print) /Usage << /View << /ViewState /OFF >> >> >>",
            "<< /Type /OCMD " + rule.replaceAll("\\bON\\b", "10 0 R").replaceAll("\\bOFF\\b", "11 0 R") + " >>",
            "<< /Name (Bare) >>",
            "<< /Type /OCMD /VE 16 0 R >>"
        };
        StringBuilder whole = new StringBuilder("%PDF-1.7\n");
        for (int number = 1; number <= objects.length; number++) {
            whole.append("%d 0 obj\n%s\nendobj\n".formatted(number, objects[number - 1]));
        }
        int rules = objects.length + 1;
        for (int number = rules; number < rules + 30; number++) {
            whole.append("%1$d 0 obj\n[/Or %2$d 0 R %2$d 0 R]\nendobj\n".formatted(number, number + 1));
        }
        whole.append("%d 0 obj\n[/Or 11 0 R]\nendobj\n".formatted(rules + 30));
        String partOfAPage = "/Type /XObject /Subtype /Form /BBox [0 0 600 800] /Resources 5 0 R";
        String transparent = " /Group << /S /Transparency >>";
        String[] more = {
            stream(partOfAPage + transparent, form),
            stream(partOfAPage + transparent + " /OC 11 0 R", form),
            stream(partOfAPage + " /Filter /DCTDecode", form),
            stream(partOfAPage + " /OC 51 0 R", form),
            "<< /Type /OCG /Name (Named) /ActualText (layer) >>"
        };
        for (int number = 0; number < more.length; number++) {
            whole.append("%d 0 obj\n%s\nendobj\n".formatted(rules + 31 + number, more[number]));
        }
        whole.append("trailer << /Root 1 0 R /Size 52 >>\n%%EOF\n");
        return Files.write(folder.resolve("layers.pdf"), whole.toString().getBytes(StandardCharsets.ISO_8859_1));
    }

    private static String stream(String told, String content) {
        return "<< " + told + " /Length " + content.length() + " >> stream\n" + content + "\nendstream";
    }

    private String widthsOf(Path file) {
        PdfPage page = read(file).pages().getFirst();
        String rectangles = page.filledRectangles().stream()
                .map(filled -> String.valueOf(Math.round(filled.place().width())))
                .collect(Collectors.joining(" "));
        String pictures = page.images().stream()
                .map(image -> String.valueOf(Math.round(image.width())))
                .collect(Collectors.joining(" "));

        assertThat(pictures).isEqualTo(rectangles);
        return rectangles;
    }

    private static String drawn(String orders) {
        return orders.replaceAll("(\\d\\d)", "10 10" + FIGURE.replace("%1$d", "$1"));
    }

    @ParameterizedTest
    @CsvSource({
        "11 /OC /On BDC 22 EMC 33, 11 22 33",
        "11 /OC /Off BDC 22 EMC 33, 11 33",
        "11 /OC /Print BDC 22 EMC 33, 11 33",
        // Only a mark of a layer hides, and it hides all that is inside it.
        "11 /Span /Off BDC 22 EMC 33, 11 22 33",
        "/OC /Off BDC 11 /OC /On BDC 22 EMC 33 EMC 44, 44",
        "/OC /Off BDC /Span << >> BDC 11 EMC 22 EMC 33, 33",
        "/OC /Off BDC /Span /Unknown BDC 11 EMC 22 EMC 33, 33",
        "/OC /On BDC 11 /OC /Off BDC 22 EMC 33 EMC 44, 11 33 44",
        "/OC /Off BDC 11 EMC EMC EMC 22 /OC /Off BDC 33, 22",
        "/OC /Off BDC q 0 0 5 5 re W n EMC 11 Q 22, 22",
        "/OC /Off BDC /OC /Off BDC 11 EMC 22 EMC 33, 33",
        "/OC /Bare BDC 11 EMC, 11"
    })
    void whatIsOnAHiddenLayerIsNotTold(String orders, String told) throws Exception {
        assertThat(widthsOf(file(USUAL, drawn(orders), ""))).isEqualTo(told);
    }

    // A word is written for each number, one under another.
    private static String written(String orders) {
        return " BT /F 12 Tf 30 700 Td ET "
                + orders.replaceAll("(\\d)(\\d)", " BT /F 12 Tf 30 7$1$2 Td (n$1$2) Tj ET ");
    }

    @ParameterizedTest
    @CsvSource({
        "11 /OC /On BDC 22 EMC 33, n33 n22 n11",
        "11 /OC /Off BDC 22 EMC 33, n33 n11",
        "11 /OC /Print BDC 22 EMC 33, n33 n11",
        "11 /Span /Off BDC 22 EMC 33, n33 n22 n11",
        "/OC /Off BDC 11 /OC /On BDC 22 EMC 33 EMC 44, n44",
        "/OC /Off BDC /Span << >> BDC 11 EMC 22 EMC 33, n33",
        "/OC /Off BDC /OC /Off BDC 11 EMC 22 EMC 33, n33",
        "/OC /Off BDC 11 EMC EMC EMC 22 /OC /Off BDC 33, n22",
        "/OC /Rule BDC 11 EMC 22, n22",
        // The text the file gives instead of its signs is not seen either.
        "/OC /Off BDC /Span << /ActualText (lost) >> BDC 11 EMC EMC 22, n22",
        "/OC /On BDC /Span << /ActualText (told) >> BDC 11 EMC EMC 22, n22 told",
        "/Span << /ActualText (told) >> BDC 11 /OC /Off BDC 22 0 0 200 900 re f EMC EMC 33, n33 n11",
        "/Span << /ActualText (told) >> BDC /OC /Off BDC 11 EMC EMC 22, n22",
        "/Span << /ActualText (told) >> BDC 11 /Fm Do EMC 22, n22 told",
        // The library does not know the property, but the mark has an end all the same.
        "/OC /Off BDC /Span /Unknown BDC 11 EMC 22 EMC 33, n33",
        "/OC /Off BDC 11 EMC /Span << /ActualText (told) >> BDC 22 EMC, told",
        // A text without its end is not taken, and the hidden layer stays hidden.
        "/OC /Off BDC 11 EMC 22 /Span << /ActualText (endless) >> BDC 33, n33 n22"
    })
    void theTextOfAHiddenLayerIsNotTold(String orders, String told) throws Exception {
        assertThat(String.join(
                        " ",
                        textsOf(read(file(USUAL, written(orders), "", "/OCGs OFF"))
                                .pages()
                                .getFirst())))
                .isEqualTo(told);
    }

    @ParameterizedTest
    @CsvSource({
        "/Fm Do 33, n33 n11, 11",
        "/FmOff Do 33, n33, 11",
        "/OC /Off BDC /Fm Do EMC 33, n33, 11",
        "/Fm Do 33, n33 n11, 11 /OC /Off BDC 22",
        "/Fm Do 33, n33 n11, 11 /OC /Off BDC /OC /On BDC 22",
        "/Gr Do 33, n33 n11, 11",
        "/GrOff Do 33, n33, 11",
        // Packed as a picture, so it has no orders.
        "/Picture Do 33, n33, 11",
        // What the file says of a layer is no text of the page.
        "/FmNamed Do 33, n33 n11, 11",
        // The part calls itself twice: it is gone through until the first hidden sign.
        "/Span << /ActualText (told) >> BDC 22 /FmOff Do EMC 33, n33 n22, /FmOff Do /FmOff Do 11"
    })
    void theTextOfAPartDrawnApartMayBeOnAHiddenLayer(String orders, String told, String part) throws Exception {
        assertThat(String.join(
                        " ",
                        textsOf(read(file(USUAL, written(orders), written(part)))
                                .pages()
                                .getFirst())))
                .isEqualTo(told);
    }

    // The given text stands as long as nothing of its signs is hidden. The part drawn apart holds what is in the
    // brackets.
    @ParameterizedTest
    @CsvSource({
        "SEEN /OC /Off BDC EMC, '', true",
        "/OC /Off BDC EMC SEEN, '', true",
        "SEEN /OC /Off BDC q Q EMC, '', true",
        "SEEN /OC /Off BDC 50 500 m f EMC, '', true",
        "SEEN /OC /Off BDC 50 500 2 12 re n EMC, '', true",
        "SEEN /OC /Off BDC BT /F 12 Tf 70 500 Td (  ) Tj ET EMC, '', true",
        "SEEN /FmOff Do, '', true",
        "SEEN /FmOff Do, /Span << >> BDC q Q EMC, true",
        "SEEN /Fm Do, 70 500 2 12 re f, true",
        "SEEN /OC /Off BDC BT /F 12 Tf 70 500 Td (n) Tj ET EMC, '', false",
        "SEEN /OC /Off BDC 70 500 2 12 re f EMC, '', false",
        "SEEN /OC /Off BDC q 9 0 0 12 70 500 cm /Im Do Q EMC, '', false",
        "SEEN /OC /Off BDC q 9 0 0 12 70 500 cm BI /W 1 /H 1 /BPC 8 /CS /G ID x EI Q EMC, '', false",
        "SEEN /ImOff Do, '', false",
        "SEEN /FmOff Do, 70 500 2 12 re f, false",
        "SEEN /FmOff Do, /Span << >> BDC EMC 70 500 2 12 re f, false",
        "/OC /Off BDC 70 500 2 12 re f EMC SEEN, '', false"
    })
    void aGivenTextIsTakenWhenNothingOfItsSignsIsHidden(String orders, String part, boolean isTaken) throws Exception {
        String printed = "BT /F 12 Tf 50 500 Td (x) Tj ET";
        String drawn = "50 500 2 12 re f";

        assertThat(wordsUnderTheText(orders.replace("SEEN", printed), part)).isEqualTo(isTaken ? "I" : "x");
        assertThat(wordsUnderTheText(orders.replace("SEEN", drawn), part)).isEqualTo(isTaken ? "I" : "");
    }

    private String wordsUnderTheText(String orders, String part) throws Exception {
        Path file = file(USUAL, "/Span << /ActualText (I) >> BDC " + orders + " EMC", part);

        return String.join(" ", textsOf(read(file).pages().getFirst()));
    }

    // A letter drawn as a picture is read by the text that the file gives for it.
    @ParameterizedTest
    @CsvSource({"/Im, I", "/ImOff, ''", "/ImOff Do /Im, ''"})
    void aLetterDrawnByAPictureMayBeOnAHiddenLayer(String picture, String told) throws Exception {
        String orders = "/Span << /ActualText (I) >> BDC q 9 0 0 12 50 500 cm " + picture + " Do Q EMC";

        assertThat(String.join(
                        " ", textsOf(read(file(USUAL, orders, "")).pages().getFirst())))
                .isEqualTo(told);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aLinkMayBeOnAHiddenLayer(boolean isSeen) {
        Path file = changedPdf(
                folder,
                document -> {
                    COSArray hidden = new COSArray();
                    COSDictionary settings = new COSDictionary();
                    settings.setItem(COSName.OFF, hidden);
                    COSDictionary layers = new COSDictionary();
                    layers.setItem(COSName.D, settings);
                    document.getDocumentCatalog().getCOSObject().setItem(COSName.OCPROPERTIES, layers);
                    COSDictionary layer = new COSDictionary();
                    layer.setItem(COSName.TYPE, COSName.OCG);
                    document.getPage(0)
                            .getAnnotations()
                            .getFirst()
                            .getCOSObject()
                            .setItem(COSName.OC, layer);
                    if (!isSeen) {
                        hidden.add(layer);
                    }
                },
                link("https://example.org", new PDRectangle(10, 10, 50, 20)));

        assertThat(read(file).pages().getFirst().links()).hasSize(isSeen ? 1 : 0);
    }

    // The marks of a link: 2 hides it, 32 leaves it for the print only, 4 prints it too. The page is 400 by 600.
    @ParameterizedTest
    @CsvSource({
        "2, 10, 10, 50, 20, 0",
        "32, 10, 10, 50, 20, 0",
        "4, 10, 10, 50, 20, 1",
        "0, 400, 10, 50, 20, 0",
        "0, 450, 10, 50, 20, 0",
        "0, 380, 10, 50, 20, 1",
        "0, -50, 10, 50, 20, 0",
        "0, -49, 10, 50, 20, 1",
        "0, 10, 600, 50, 20, 0",
        "0, 10, -20, 50, 20, 0",
        "0, 10, -19, 50, 20, 1",
        "0, 10, 10, 0, 20, 0",
        "0, 10, 10, 0.01, 20, 0",
        "0, 10, 10, 50, 0, 0"
    })
    void aLinkThatCannotBePressedIsNotTold(int marks, float x, float y, float width, float height, int links) {
        for (int turn : List.of(0, 90)) {
            Path file = changedPdf(
                    folder,
                    document -> {
                        document.getPage(0).setRotation(turn);
                        document.getPage(0).getAnnotations().getFirst().setAnnotationFlags(marks);
                    },
                    link("https://example.org", new PDRectangle(x, y, width, height)));

            assertThat(read(file).pages().getFirst().links()).hasSize(links);
        }
    }

    @Test
    void aFileWhoseTextIsAllHiddenHasNoText() throws Exception {
        assertThat(reader.inspect(file(USUAL, written("/OC /Off BDC 11 EMC"), ""), 30, () -> true)
                        .hasText())
                .isFalse();
        assertThat(reader.inspect(file(USUAL, written("/OC /On BDC 11 EMC"), ""), 30, () -> true)
                        .hasText())
                .isTrue();
    }

    // ON is a layer that is seen and OFF one that is not.
    @ParameterizedTest
    @CsvSource({
        "/OCGs [ON OFF], true",
        "/OCGs [OFF OFF], false",
        "/OCGs OFF, false",
        "/OCGs ON, true",
        "/OCGs [ON OFF] /P /AnyOn, true",
        "/OCGs [ON OFF] /P /AllOn, false",
        "/OCGs [ON ON] /P /AllOn, true",
        "/OCGs [ON OFF] /P /AnyOff, true",
        "/OCGs [ON ON] /P /AnyOff, false",
        "/OCGs [ON OFF] /P /AllOff, false",
        "/OCGs [OFF OFF] /P /AllOff, true",
        // No layer is named.
        "/P /AllOn, true",
        "/OCGs [null] /P /AnyOn, true",
        // A rule of its own goes before the list.
        "/OCGs OFF /VE [], false",
        "/OCGs OFF /VE [/And ON ON], true",
        "/OCGs ON /VE [/And ON OFF], false",
        "/OCGs OFF /VE [/Or OFF ON], true",
        "/OCGs ON /VE [/Or OFF OFF], false",
        "/OCGs OFF /VE [/Not OFF], true",
        "/OCGs ON /VE [/Not ON], false",
        "/OCGs OFF /VE [/And [/Not OFF] [/Or OFF ON]], true",
        "/OCGs ON /VE [/And [/Not OFF] [/Or OFF OFF]], false",
        // What is no layer and no rule says nothing.
        "/OCGs OFF /VE [/Xor OFF OFF], true",
        "/OCGs OFF /VE [/And null ON], true",
        "/OCGs OFF /VE [17 OFF], true"
    })
    void aRuleTellsWhenSeveralLayersAreSeen(String rule, boolean seen) throws Exception {
        assertThat(widthsOf(file(USUAL, drawn("/OC /Rule BDC 11 EMC 22"), "", rule)))
                .isEqualTo(seen ? "11 22" : "22");
    }

    // The layers seen when the file is opened: the usual state and the exceptions from it.
    @ParameterizedTest
    @CsvSource({
        "'', 11 22",
        "/OFF [11 0 R], 11",
        "/OFF [null 11 0 R 10 0 R], ''",
        "/BaseState /ON /OFF [10 0 R], 22",
        "/BaseState /OFF, ''",
        "/BaseState /OFF /ON [11 0 R], 22",
        "/BaseState /OFF /ON [10 0 R 11 0 R] /OFF [11 0 R], 11",
        "/OFF 11, 11 22"
    })
    void theFileSaysWhichLayersAreSeen(String settings, String told) throws Exception {
        assertThat(widthsOf(file(settings, drawn("/OC /On BDC 11 EMC /OC /Off BDC 22 EMC"), "")))
                .isEqualTo(told);
    }

    @ParameterizedTest
    @CsvSource({
        "/Fm Do 33, 11 33, 11",
        "/FmOff Do 33, 33, 11",
        "/OC /Off BDC /Fm Do EMC 33, 33, 11",
        // A part ends what it began and nothing more.
        "/Fm Do 33, 11 33, 11 /OC /Off BDC 22",
        "/Fm Do 33, 11 33, 11 /OC /Off BDC /Span << >> BDC 22 EMC",
        "/OC /Off BDC /Fm Do 33 EMC 44, 44, EMC 11",
        "/OC /On BDC /Fm Do 33 EMC 44, 11 33 44, EMC 11 /OC /Off BDC",
        "/Fm Do /Fm Do, 11 11, 11 /OC /Off BDC"
    })
    void aPartDrawnApartMayBeOnAHiddenLayer(String orders, String told, String part) throws Exception {
        assertThat(widthsOf(file(USUAL, drawn(orders), drawn(part)))).isEqualTo(told);
    }

    @Test
    void aPictureMayBeOnAHiddenLayerItself() throws Exception {
        Path file = file(USUAL, "20 0 0 20 10 10 cm /Im Do 1 0 0 1 5 0 cm /ImOff Do", "");

        assertThat(read(file).pages().getFirst().images()).hasSize(1);
    }

    @Test
    void aFileWithoutSettingsOfLayersShowsAll() {
        assertThat(onlyPageOf(orders("/OC << /Type /OCG >> BDC 10 10 20 20 re f EMC"))
                        .filledRectangles())
                .hasSize(1);
    }

    // Each rule names the next one twice, so thirty of them ask for a thousand millions of answers.
    @Test
    @Timeout(60)
    void aRuleThatAsksWithoutEndIsRefused() throws Exception {
        Path file = file(USUAL, "/OC /Endless BDC 10 10 20 20 re f EMC", "");

        assertThatThrownBy(() -> read(file)).isInstanceOf(UnreadablePdfException.class);
    }
}
