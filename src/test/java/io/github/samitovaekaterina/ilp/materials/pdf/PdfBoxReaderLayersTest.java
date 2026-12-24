package io.github.samitovaekaterina.ilp.materials.pdf;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.orders;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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
            "<< /Properties << /On 10 0 R /Off 11 0 R /Print 12 0 R /Rule 13 0 R /Bare 14 0 R /Endless 15 0 R >> /XObject << /Im 6 0 R /ImOff 7 0 R /Fm 8 0 R"
                    + " /FmOff 9 0 R >> >>",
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
        whole.append("trailer << /Root 1 0 R /Size 47 >>\n%%EOF\n");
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
        "/OC /On BDC 11 /OC /Off BDC 22 EMC 33 EMC 44, 11 33 44",
        "/OC /Off BDC 11 EMC EMC EMC 22 /OC /Off BDC 33, 22",
        "/OC /Off BDC q 0 0 5 5 re W n EMC 11 Q 22, 22",
        "/OC /Off BDC /OC /Off BDC 11 EMC 22 EMC 33, 33",
        "/OC /Bare BDC 11 EMC, 11"
    })
    void whatIsOnAHiddenLayerIsNotTold(String orders, String told) throws Exception {
        assertThat(widthsOf(file(USUAL, drawn(orders), ""))).isEqualTo(told);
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
