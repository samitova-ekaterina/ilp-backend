package io.github.samitovaekaterina.ilp.materials.pdf;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.changedPdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.font;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.image;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.link;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.nothing;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.orders;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.signOfAFontMadeOfDrawings;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.text;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.together;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.write;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.awt.Color;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName;
import org.apache.pdfbox.pdmodel.graphics.color.PDColor;
import org.apache.pdfbox.pdmodel.graphics.color.PDPattern;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.util.Matrix;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PdfBoxReaderDrawingsTest extends PdfReadingTestBase {

    // Pictures, links and filled rectangles.

    @Test
    void aPictureStandsWhereItWasDrawn() {
        PdfPage page = onlyPageOf(image(100, 200, 80, 40));

        assertThat(page.images()).hasSize(1);
        assertPlace(page.images().getFirst(), 100, 600 - 200 - 40, 80, 40);
    }

    @Test
    void aPictureInsideAFormIsFoundToo() {
        PdfPage page = onlyPageOf((document, sheet, content) -> {
            PDFormXObject form = new PDFormXObject(document);
            form.setBBox(new PDRectangle(0, 0, 200, 200));
            form.setResources(new PDResources());
            form.getResources().put(COSName.getPDFName("Im"), TestPdfs.picture(document));
            try (var bytes = form.getStream().createOutputStream()) {
                bytes.write("60 0 0 30 10 20 cm /Im Do".getBytes(StandardCharsets.US_ASCII));
            }
            content.transform(Matrix.getTranslateInstance(100, 100));
            content.drawForm(form);
        });

        assertThat(page.images()).hasSize(1);
        assertPlace(page.images().getFirst(), 110, 600 - 120 - 30, 60, 30);
    }

    @Test
    void aLinkHasItsAddressAndItsPlace() {
        PdfPage page = onlyPageOf(link("https://example.org/a?b=c", new PDRectangle(50, 480, 100, 20)));

        assertThat(page.links()).hasSize(1);
        assertThat(page.links().getFirst().address()).isEqualTo("https://example.org/a?b=c");
        assertPlace(page.links().getFirst().place(), 50, 100, 100, 20);
    }

    @Test
    void aLinkWithoutAnAddressOrWithoutAPlaceIsLeftOut() {
        PdfPage page = onlyPageOf(together(
                (document, sheet, content) -> {
                    PDAnnotationLink inside = new PDAnnotationLink();
                    inside.setRectangle(new PDRectangle(10, 10, 10, 10));
                    sheet.getAnnotations().add(inside);
                },
                link("\u0000 ", new PDRectangle(20, 10, 10, 10)),
                (document, sheet, content) -> {
                    link("https://example.org/", new PDRectangle(30, 10, 10, 10))
                            .on(document, sheet, content);
                    sheet.getAnnotations().getLast().getCOSObject().removeItem(COSName.RECT);
                }));

        assertThat(page.links()).isEmpty();
    }

    @Test
    void aFilledRectangleUnderAWordHasItsPlaceAndItsColour() {
        PdfPage page = onlyPageOf((document, sheet, content) -> {
            content.setNonStrokingColor(new Color(0xF1, 0xC4, 0x0F));
            content.addRect(48, 497, 40, 14);
            content.fill();
            content.setNonStrokingColor(Color.BLACK);
            text("Lesson", FontName.HELVETICA, 12, 50, 500).on(document, sheet, content);
        });

        assertThat(page.filledRectangles()).hasSize(1);
        assertPlace(page.filledRectangles().getFirst().place(), 48, 600 - 497 - 14, 40, 14);
        assertThat(page.filledRectangles().getFirst().colour()).isEqualTo(new PdfColour(0xF1, 0xC4, 0x0F));
        assertThat(textsOf(page)).containsExactly("Lesson");
    }

    @ParameterizedTest
    @ValueSource(strings = {"f", "f*", "B", "B*", "b", "b*"})
    void aRectangleDrawnByLinesIsFoundWhateverFillsIt(String filling) {
        PdfPage page = onlyPageOf(orders("0 1 0 rg 100 200 m 180 200 l 180 240 l 100 240 l h " + filling));

        assertThat(page.filledRectangles()).hasSize(1);
        assertPlace(page.filledRectangles().getFirst().place(), 100, 360, 80, 40);
        assertThat(page.filledRectangles().getFirst().colour()).isEqualTo(new PdfColour(0, 255, 0));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                // Not closed: the filling closes it itself.
                "100 200 m 180 200 l 180 240 l 100 240 l f",
                // Closed by a line back to the start and by the mark of the end as well.
                "100 200 m 180 200 l 180 240 l 100 240 l 100 200 l h f",
                // Begins with an upright side.
                "100 200 m 100 240 l 180 240 l 180 200 l h f",
                // A corner is named twice.
                "100 200 m 180 200 l 180 200 l 180 240 l 100 240 l h f",
                // Drawn from the opposite corner.
                "180 240 -80 -40 re f",
                // Corners that are off by a rounding: across, up, a corner named twice and the return to the start.
                "100 200 m 180 200.015625 l 180 240 l 100 240 l h f",
                "100 200 m 180 200 l 180.015625 240 l 100 240 l h f",
                "100 200 m 180 200 l 180.015625 200 l 180 240 l 100 240 l h f",
                "100 200 m 180 200 l 180 240 l 100 240 l 100 200.015625 l h f"
            })
    void aRectangleIsFoundHoweverItIsDrawn(String drawing) {
        PdfPage page = onlyPageOf(orders(drawing));

        assertThat(page.filledRectangles()).hasSize(1);
        assertPlace(page.filledRectangles().getFirst().place(), 100, 360, 80, 40);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                // Three corners, five corners and a side that leans.
                "100 200 m 180 200 l 180 240 l h f",
                "100 200 m 180 200 l 180 240 l 140 260 l 100 240 l h f",
                "100 200 m 180 200 l 190 240 l 100 240 l h f",
                "100 200 m 180 210 l 180 240 l 100 240 l h f",
                // A side that is a curve.
                "100 200 m 180 200 l 180 240 l 100 240 l 90 230 90 210 100 200 c h f",
                // No width and no height.
                "100 200 0 40 re f",
                "100 200 80 0 re f",
                // Only outlined, only used to cut, not painted at all.
                "100 200 80 40 re S",
                "100 200 80 40 re W n",
                "100 200 80 40 re n",
                // Outlined or dropped first, so nothing is left for the filling.
                "100 200 80 40 re S f",
                "100 200 80 40 re n f",
                // Corners that are off by more than a rounding: a side leans, or the start is not reached.
                "100 200 m 180 200.03125 l 180 240 l 100 240 l h f",
                "100 200 m 180 200 l 180.03125 240 l 100 240 l h f",
                "100 200 m 180 200 l 180 240 l 100 240 l 100 200.03125 l h f"
            })
    void whatIsNotAFilledRectangleIsLeftOut(String drawing) {
        assertThat(onlyPageOf(orders(drawing)).filledRectangles()).isEmpty();
    }

    @Test
    void severalRectanglesFilledAtOnceAreToldApart() {
        PdfPage page = onlyPageOf(orders("10 10 20 20 re 50 10 20 20 re f 90 10 20 20 re f"));

        assertThat(page.filledRectangles())
                .extracting(filled -> filled.place().left())
                .containsExactly(10f, 50f, 90f);
    }

    @Test
    void aFillingWithoutAColourOfItsOwnIsToldWithoutAColour() {
        PdfPage page = onlyPageOf((document, sheet, content) -> {
            content.setNonStrokingColor(new PDColor(COSName.getPDFName("P0"), new PDPattern(null)));
            content.addRect(100, 200, 80, 40);
            content.fill();
        });

        assertThat(page.filledRectangles()).hasSize(1);
        assertThat(page.filledRectangles().getFirst().colour()).isNull();
    }

    @Test
    void theSignsOfAFontMadeOfPicturesAreNotPicturesOfThePage() {
        PdfPage page = onlyPageOf(signOfAFontMadeOfDrawings());

        assertThat(page.images()).isEmpty();
        assertThat(page.filledRectangles()).isEmpty();
    }

    // The page as it is seen: turned, cut, without text.

    @ParameterizedTest
    @CsvSource({
        // How the page is turned; the place of a rectangle that lies 30 from the left and 50 from the bottom.
        "0, 400, 600, 30, 530, 100, 20",
        "90, 600, 400, 50, 30, 20, 100",
        "180, 400, 600, 270, 50, 100, 20",
        "270, 600, 400, 530, 270, 20, 100"
    })
    void placesAreCountedOnThePageAsItIsSeen(
            int turn, float width, float height, float left, float top, float placeWidth, float placeHeight) {
        Path file = changedPdf(
                folder,
                document -> document.getPage(0).setRotation(turn),
                together(
                        orders("30 50 100 20 re f"),
                        image(30, 50, 100, 20),
                        link("https://example.org/", new PDRectangle(30, 50, 100, 20))));

        PdfPage page = read(file).pages().getFirst();

        assertThat(page.width()).isEqualTo(width);
        assertThat(page.height()).isEqualTo(height);
        assertPlace(page.filledRectangles().getFirst().place(), left, top, placeWidth, placeHeight);
        assertPlace(page.images().getFirst(), left, top, placeWidth, placeHeight);
        assertPlace(page.links().getFirst().place(), left, top, placeWidth, placeHeight);
    }

    @Test
    void aWordOnATurnedPageStandsWhereItIsSeen() throws IOException {
        Path file = changedPdf(
                folder,
                document -> document.getPage(0).setRotation(90),
                (document, sheet, content) ->
                        write(content, font(FontName.HELVETICA), 12, new Matrix(0, 1, -1, 0, 100, 50), "word"));

        PdfWord word = read(file).pages().getFirst().lines().getFirst().words().getFirst();

        float length = font(FontName.HELVETICA).getStringWidth("word") / 1000 * 12;
        assertPlace(word.place(), 50, 100 - 12, length, 12);
    }

    // Beyond the corner, then only touching the right side and the upper side of the page.
    @ParameterizedTest
    @CsvSource({"1000, 1000", "400, 0", "0, 600"})
    void aVisiblePartThatLiesOutsideThePageMeansTheWholePage(float left, float low) {
        Path file = changedPdf(
                folder,
                document -> document.getPage(0).setCropBox(new PDRectangle(left, low, 50, 50)),
                together(orders("50 80 100 20 re f"), text("word", FontName.HELVETICA, 12, 50, 80)));

        PdfPage page = read(file).pages().getFirst();

        assertThat(page.width()).isEqualTo(400);
        assertThat(page.height()).isEqualTo(600);
        assertPlace(page.filledRectangles().getFirst().place(), 50, 600 - 80 - 20, 100, 20);
        assertThat(page.lines().getFirst().words().getFirst().place().left()).isCloseTo(50, within(CLOSE));
        assertThat(page.lines().getFirst().words().getFirst().place().top()).isCloseTo(600 - 80 - 12, within(CLOSE));
    }

    @Test
    void placesAreCountedFromTheCornerOfTheVisiblePart() {
        Path file = changedPdf(
                folder,
                document -> document.getPage(0).setCropBox(new PDRectangle(20, 40, 300, 500)),
                together(orders("50 80 100 20 re f"), text("word", FontName.HELVETICA, 12, 50, 80)));

        PdfPage page = read(file).pages().getFirst();

        assertThat(page.width()).isEqualTo(300);
        assertThat(page.height()).isEqualTo(500);
        assertPlace(page.filledRectangles().getFirst().place(), 30, 500 - 40 - 20, 100, 20);
        assertThat(page.lines().getFirst().words().getFirst().place().left()).isCloseTo(30, within(CLOSE));
        assertThat(page.lines().getFirst().words().getFirst().place().top()).isCloseTo(500 - 40 - 12, within(CLOSE));
    }

    @Test
    void thePagesWithoutTextAreNamedByTheirNumbers() {
        PdfDocument document = read(pdf(folder, nothing(), text("text"), image(10, 10, 50, 50), text("more")));

        assertThat(document.pages()).extracting(PdfPage::number).containsExactly(1, 2, 3, 4);
        assertThat(document.pagesWithoutText()).containsExactly(1, 3);
    }
}
