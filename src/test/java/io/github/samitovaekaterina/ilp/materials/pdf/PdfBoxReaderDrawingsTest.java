package io.github.samitovaekaterina.ilp.materials.pdf;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.changedPdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.font;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.fontWithBrokenLines;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.Change;
import io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.Drawing;
import java.awt.Color;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName;
import org.apache.pdfbox.pdmodel.graphics.color.PDColor;
import org.apache.pdfbox.pdmodel.graphics.color.PDPattern;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDTransparencyGroup;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.apache.pdfbox.pdmodel.interactive.action.PDURIDictionary;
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

    // What a filling really covers.

    @ParameterizedTest
    @CsvSource({
        // The angle; the frame of a rectangle of 100 by 40 that is turned around its corner at 200, 200.
        "30, 180, 315.36, 106.60, 84.64",
        "45, 171.72, 301.01, 98.99, 98.99",
        "90, 160, 300, 40, 100"
    })
    void aRectangleTurnedByAnyAngleHasTheFrameAroundIt(double angle, float left, float top, float width, float height) {
        for (String drawing : List.of(
                "0 0 100 40 re f", "0 0 m 100 0 l 100 40 l 0 40 l h f", "0 0 m 0 40 l 100 40 l 100 0 l 0 0 l f")) {
            PdfPage page = onlyPageOf((document, sheet, content) -> {
                content.transform(Matrix.getRotateInstance(Math.toRadians(angle), 200, 200));
                orders(drawing).on(document, sheet, content);
            });

            assertThat(page.filledRectangles()).as(drawing).hasSize(1);
            assertPlace(page.filledRectangles().getFirst().place(), left, top, width, height);
        }
    }

    // The lines go along the page and not along the drawing, or along neither of them.
    @ParameterizedTest
    @CsvSource({
        "0 0 m 100 100 l 200 0 l 100 -100 l h f, 1",
        "0 0 m 100 0 l 130 40 l 0 40 l h f, 0",
        "0 0 m 100 0 l 100 40 l -30 40 l h f, 0",
        "0 0 m 100 0 l 100 40 l 0 70 l h f, 0",
        "0 0 m 100 30 l 100 70 l 0 70 l h f, 0",
        "0 0 m 100 0 l 100 40 l 0 40 l 0 40 -20 20 0 0 c f, 0",
        "0 0 m 100 30 l 70 130 l -30 100 l h f, 0"
    })
    void linesOfATurnedDrawingMakeARectangleOnlyAlongThePageOrTheDrawing(String drawing, int rectangles) {
        PdfPage page = onlyPageOf((document, sheet, content) -> {
            content.transform(Matrix.getRotateInstance(Math.toRadians(45), 100, 200));
            orders(drawing).on(document, sheet, content);
        });

        assertThat(page.filledRectangles()).hasSize(rectangles);
    }

    @ParameterizedTest
    @CsvSource({
        // The whole and what is cut out of its middle, by both rules of filling and by the direction of the second.
        "10 10 100 100 re 30 30 20 20 re f*, 10",
        "10 10 100 100 re 30 30 20 20 re f, '10 30'",
        "10 10 100 100 re 30 50 20 -20 re f, 10",
        // The empty part reaches the middle, and a thin frame is left of the whole.
        "10 10 100 100 re 11 11 98 98 re f*, 10",
        "10 10 100 100 re 11 11 98 98 re B*, 10",
        // Two apart and one inside the empty part of another.
        "10 10 20 20 re 50 10 20 20 re f*, '10 50'",
        "10 10 100 100 re 30 30 60 60 re 50 50 20 20 re f*, '10 50'",
        // What is cut out is drawn by lines, and a rectangle is cut out of what is drawn by curves.
        "10 10 100 100 re 30 30 m 50 30 l 50 50 l 30 50 l f*, 10",
        "10 10 m 10 200 200 200 200 10 c 90 30 20 20 re f*, ''",
        // Only the corners are cut out of the whole.
        "10 10 90 90 re 10 10 9 9 re 91 10 9 9 re 10 91 9 9 re 91 91 9 9 re f*, 10",
        // Only the middles of the sides are cut out of the whole.
        "10 10 90 90 re 50 10 10 5 re 50 95 10 5 re 10 50 5 10 re 95 50 5 10 re f*, 10",
        // The corners and the middles of the sides are cut out at once, and then the whole border.
        "10 10 90 90 re 10 10 9 9 re 91 10 9 9 re 10 91 9 9 re 91 91 9 9 re"
                + " 50 10 10 5 re 50 95 10 5 re 10 50 5 10 re 95 50 5 10 re f*, 10",
        "10 10 90 90 re 10 10 90 9 re 10 91 90 9 re 10 19 9 72 re 91 19 9 72 re f*, 10",
        // The whole is covered with smaller rectangles, and each of them is painted.
        "10 10 20 10 re 10 10 10 10 re 20 10 10 10 re f, '10 10 20'",
        // The same with a turned part, a round part and a triangle in the middle.
        "10 10 90 90 re 55 20 m 90 55 l 55 90 l 20 55 l h f*, 10",
        "10 10 90 90 re 30 30 m 30 80 80 80 80 30 c h f*, 10",
        // The same place twice leaves nothing by the second rule.
        "10 10 20 20 re 10 10 20 20 re f*, ''",
        // A figure of lines after a rectangle begins at its corner.
        "10 10 20 20 re 60 10 l 60 40 l 10 40 l f, '10 10'"
    })
    void whatTheFillingLeavesEmptyIsNotAFilledRectangle(String drawing, String lefts) {
        assertThat(onlyPageOf(orders(drawing)).filledRectangles().stream()
                        .map(filled -> String.valueOf(Math.round(filled.place().left())))
                        .collect(Collectors.joining(" ")))
                .isEqualTo(lefts);
    }

    // Each way draws two squares that touch at a corner.
    @ParameterizedTest
    @ValueSource(
            strings = {
                "100 100 20 20 re",
                "100 100 m 120 100 l 120 120 l 100 120 l h",
                "100 100 m 120 100 l 120 120 l 100 120 l h h",
                "100 100 m 120 100 l 120 120 l 100 120 l h 100 100 m",
                "100 100 m 120 100 l 120 120 l 100 120 l 100 100 l h"
            })
    void aLineAfterAClosedFigureStartsANewOneFromItsCorner(String first) {
        PdfPage page = onlyPageOf(orders(first + " 80 100 l 80 80 l 100 80 l h f"));

        assertThat(page.filledRectangles())
                .extracting(filled -> Math.round(filled.place().left()))
                .containsExactly(100, 80);
    }

    @ParameterizedTest
    @CsvSource({
        // The seen part lies in what the filling leaves empty, then reaches the paint, then holds a smaller rectangle.
        "30 30 20 20, f*, 0",
        "30 30 20 20, f, 2",
        "30 30 60 60, f*, 1",
        "15 15 20 20, f*, 1"
    })
    void onlyThePaintOnTheSeenPartCounts(String seen, String filling, int told) {
        String size = seen.startsWith("30 30 60") ? "20 20 60 60" : "20 20 80 80";
        PdfPage page =
                onlyPageOf(orders("q " + seen + " re W n 1 1 0 rg 10 10 100 100 re " + size + " re " + filling + " Q"));

        assertThat(page.filledRectangles()).hasSize(told);
    }

    @Test
    void aRectangleTurnedByHalfARightAngleIsSeenByItsOwnShapeAndNotByTheFrameAroundIt() {
        // The seen part is the empty corner of the frame around it.
        String turned = "0.70710678 0.70710678 -0.70710678 0.70710678 200 200 cm 0 0 100 100 re f";

        assertThat(onlyPageOf(orders("130 201 20 20 re W n " + turned)).filledRectangles())
                .isEmpty();
        assertThat(onlyPageOf(orders("190 260 20 20 re W n " + turned)).filledRectangles())
                .hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"130 201 20 20, 0", "190 260 20 20, 1", "10 10 5 5, 0", "180 201 20 20, 1", "0 0 600 800, 1"})
    void aTurnedPictureIsSeenByItsOwnShapeToo(String seen, int told) {
        PdfPage page = onlyPageOf((document, sheet, content) -> {
            orders(seen + " re W n 0.70710678 0.70710678 -0.70710678 0.70710678 200 200 cm")
                    .on(document, sheet, content);
            image(0, 0, 100, 100).on(document, sheet, content);
        });

        assertThat(page.images()).hasSize(told);
    }

    // Two leaning figures, and of the larger one a low strip is left.
    @ParameterizedTest
    @ValueSource(ints = {10, 30})
    void aLeaningRectangleIsSeenAlsoInALowStrip(int height) {
        PdfPage page = onlyPageOf(orders(
                "20 100 46.67 " + height + " re W n 0.6 0.1 0.2 0.8 20 20 cm 7 186 49 -133 re 0 15 70 190 re f"));

        assertThat(page.filledRectangles()).hasSizeGreaterThanOrEqualTo(1);
        assertThat(page.filledRectangles())
                .anySatisfy(filled -> assertThat(filled.place().width()).isGreaterThan(70));
    }

    // The curve cuts off all but an arch of seventy-five points in height.
    @ParameterizedTest
    @CsvSource({"40 70 20 20, 1", "40 76 20 20, 0"})
    void aCurveCutsOffWhatIsBehindIt(String rectangle, int told) {
        PdfPage page = onlyPageOf(orders("0 0 m 0 100 100 100 100 0 c h W n " + rectangle + " re f"));

        assertThat(page.filledRectangles()).hasSize(told);
    }

    // Three squares in each other: the paint of the smallest shows nothing of the others.
    @ParameterizedTest
    @CsvSource({
        "30 30 20 20, 10 10 100 100 re 20 20 80 80 re 30 30 20 20 re f*, 20",
        "30 30 21 21, 10 10 100 100 re 20 20 80 80 re 30 30 20 20 re f*, 20",
        "30 30 20 20, 30 30 20 20 re 20 20 80 80 re 10 10 100 100 re f*, 20",
        "30 30 20 20, 10 10 100 100 re 100 20 -80 80 re 30 30 20 20 re f, 20",
        "30 30 20 20, 10 10 100 100 re 20 20 80 80 re 30 30 20 20 re f, 100 80 20",
        "60 60 20 20, 10 10 100 100 re 20 20 80 80 re 30 30 20 20 re f*, ''",
        "0 0 600 800, 10 10 100 100 re 20 20 80 80 re 30 30 20 20 re f*, 100 20"
    })
    void thePaintBelongsToTheFiguresAboveTheLastGap(String seen, String drawing, String widths) {
        PdfPage page = onlyPageOf(orders("q " + seen + " re W n 1 1 0 rg " + drawing + " Q"));

        assertThat(page.filledRectangles().stream()
                        .map(filled -> String.valueOf(Math.round(filled.place().width())))
                        .collect(Collectors.joining(" ")))
                .isEqualTo(widths);
    }

    // Two figures of the same size cross each other or lie in one place: neither of them is inside the other.
    @ParameterizedTest
    @CsvSource({
        "20 20 60 40 re, 20 80 40 -60 re, f, 100 60 40",
        "20 20 60 40 re, 20 20 40 60 re, f, 100 60 40",
        "20 20 60 40 re, 20 20 40 60 re, f*, 100 60 40",
        "30 30 20 20 re, 30 50 20 -20 re, f, 100 20 20",
        "20 20 60 40 re, 20 20 30 60 re, f*, 100 60 30"
    })
    void theOrderOfTheFiguresChangesNothing(String one, String other, String paint, String widths) {
        for (String figures : List.of(one + " " + other, other + " " + one)) {
            PdfPage page = onlyPageOf(
                    orders("q 30 30 20 20 re W n 1 1 0 rg 10 10 100 100 re " + figures + " " + paint + " Q"));

            assertThat(page.filledRectangles())
                    .as(figures)
                    .extracting(filled -> Math.round(filled.place().width()))
                    .containsExactlyInAnyOrderElementsOf(
                            Stream.of(widths.split(" ")).map(Integer::valueOf).toList());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {54, 55, 56, 57, 58, 60, 64})
    void aSmallPlaceOfPaintIsFoundWhereverItLies(int left) {
        PdfPage page =
                onlyPageOf(orders("10 10 160 160 re 10 10 m 170 10 l 170 170 l 10 170 l 10 35 l X 35 l X 36 l Y 36 l"
                        .concat(" Y 34 l X 34 l X 35 l 10 35 l h f*")
                        .replace("X", String.valueOf(left))
                        .replace("Y", String.valueOf(left + 2))));

        assertThat(page.filledRectangles()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(floats = {1, 2, 100, 1000})
    void theUnitOfThePageDoesNotChangeWhatIsSeen(float unit) {
        String orders = "100 200 80 10 re f 100 250 80 1 re f 100 300 m 180 300 l 180 301 l 100 301 l h f"
                + " q 80 0 0 10 100 400 cm /Im Do Q q 80 0 0 1 100 450 cm /Im Do Q";
        Path file = changedPdf(
                folder,
                document -> {
                    document.getPage(0).setMediaBox(new PDRectangle(400 / unit, 600 / unit));
                    document.getPage(0).setUserUnit(unit);
                },
                (document, sheet, content) -> {
                    sheet.getResources().put(COSName.getPDFName("Im"), TestPdfs.picture(document));
                    content.transform(Matrix.getScaleInstance(1 / unit, 1 / unit));
                    orders(orders).on(document, sheet, content);
                });

        PdfPage page = read(file).pages().getFirst();

        assertThat(page.filledRectangles()).hasSize(3);
        assertThat(page.images()).hasSize(2);
        assertPlace(page.filledRectangles().get(1).place(), 100, 349, 80, 1);
        assertPlace(page.images().get(1), 100, 149, 80, 1);
    }

    @Test
    void theSearchOfEmptyPartsHasAnEnd() {
        // Every rectangle is compared with all the others: without a limit the page would take hours.
        String many = "10 10 20 20 re ".repeat(200_000) + "f";

        assertThat(onlyPageOf(orders(many)).filledRectangles()).hasSize(200_000);
    }

    @Test
    void noMoreThanTwoHundredThousandFiguresAreKeptAtOnce() {
        Path told = pdf(folder, orders("10 10 20 20 re f ".repeat(200_000) + "0 0 m n"));
        Path inOnePath = pdf(folder, orders("0 0 m ".repeat(200_001) + "n"));
        Path inManyPaths = pdf(folder, orders("0 0 m n ".repeat(400_000)));

        assertThatThrownBy(() -> read(told)).isInstanceOf(UnreadablePdfException.class);
        assertThatThrownBy(() -> read(inOnePath)).isInstanceOf(UnreadablePdfException.class);
        assertThat(read(inManyPaths).pages()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"1000, 400000", "1001, 400", "1e38, 400"})
    void aUnitThatIsAMistakeOfTheFileIsPassedOver(float unit, float width) {
        Path file = changedPdf(folder, document -> document.getPage(0).setUserUnit(unit), nothing());

        assertThat(read(file).pages().getFirst().width()).isEqualTo(width);
    }

    @Test
    void theAddressesOfAPageMayHaveAMillionCharactersAndNotOneMore() {
        // The beginning counts for each link: it is written anew in each address.
        String beginning = "https://example.org/" + "a".repeat(480) + "/";
        Path most = changedPdf(folder, commonBeginning(beginning), manyLinks(400, 1_999));
        Path tooMany = changedPdf(folder, commonBeginning(beginning), manyLinks(400, 2_000));

        assertThat(read(most).pages().getFirst().links()).hasSize(400);
        assertThatThrownBy(() -> read(tooMany)).isInstanceOf(UnreadablePdfException.class);
    }

    private static Drawing manyLinks(int count, int length) {
        return (document, sheet, content) -> {
            for (int number = 0; number < count; number++) {
                link("b".repeat(length), new PDRectangle(50, 480, 100, 20)).on(document, sheet, content);
            }
        };
    }

    private static Change commonBeginning(String address) {
        return document -> {
            COSDictionary common = new COSDictionary();
            common.setString(COSName.getPDFName("Base"), address);
            document.getDocumentCatalog().setURI(new PDURIDictionary(common));
        };
    }

    @ParameterizedTest
    @CsvSource({
        // Cut to a place aside, to a part of the rectangle, to nothing; the cutting ends with its state.
        "300 300 50 50 re W n 10 10 100 100 re f, 0",
        "300 300 50 50 re W* n 10 10 100 100 re f, 0",
        "50 50 10 10 re W n 10 10 100 100 re f, 1",
        "110 10 50 50 re W n 10 10 100 100 re f, 0",
        "10 110 50 50 re W n 10 10 100 100 re f, 0",
        "109.984375 10 50 50 re W n 10 10 100 100 re f, 0",
        "10 109.984375 50 50 re W n 10 10 100 100 re f, 0",
        "109.96875 109.96875 50 50 re W n 10 10 100 100 re f, 1",
        "10 10 50 50 re W n 200 200 50 50 re W n 10 10 100 100 re f, 0",
        "q 300 300 50 50 re W n Q 10 10 100 100 re f, 1",
        "300 300 50 50 re W n q Q 10 10 100 100 re f, 0",
        // A path cuts only what is drawn after it, and an empty one cuts nothing.
        "10 10 100 100 re W f, 1",
        "10 10 100 100 re W S 300 300 50 50 re f, 0",
        "W n 10 10 100 100 re f, 1",
        "10 10 200 200 re W n 300 300 10 10 re n 10 10 100 100 re f, 1",
        // Outside the page.
        "1000 10 100 100 re f, 0"
    })
    void onlyWhatIsNotCutOffIsTold(String drawing, int seen) {
        PdfPage page = onlyPageOf(orders(drawing));

        assertThat(page.filledRectangles()).hasSize(seen);
    }

    // The page itself is the first state.
    @ParameterizedTest
    @CsvSource({"999, 0", "1000, 1"})
    void aCutInsideTooManyStatesIsNotCounted(int states, int seen) {
        PdfPage page = onlyPageOf(orders("q ".repeat(states) + "300 300 50 50 re W n 10 10 100 100 re f"));

        assertThat(page.filledRectangles()).hasSize(seen);
    }

    @Test
    void manyCutsInsideEachOtherDoNotFillTheMemory() {
        PdfPage page = onlyPageOf(orders("q 10 10 200 200 re W n ".repeat(190_000) + "10 10 100 100 re f"));

        assertThat(page.filledRectangles()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"300, 0", "50, 1"})
    void aPictureThatIsCutOffIsNotTold(int cut, int seen) {
        PdfPage page = onlyPageOf(together(orders(cut + " " + cut + " 50 50 re W n"), image(10, 10, 100, 100)));

        assertThat(page.images()).hasSize(seen);
    }

    // The letter H is painted from 53 to 76 across and from 500 to 529 up; a dash is lower than its place on the line.
    @ParameterizedTest
    @CsvSource({
        "7 Tr 50 500 Td (H) Tj, 200 200 30 30, 0",
        "4 Tr 50 500 Td (H) Tj, 200 200 30 30, 0",
        "5 Tr 50 500 Td (H) Tj, 200 200 30 30, 0",
        "6 Tr 50 500 Td (H) Tj, 200 200 30 30, 0",
        "3 Tr 50 500 Td (H) Tj, 200 200 30 30, 1",
        "0 Tr 50 500 Td (H) Tj, 200 200 30 30, 1",
        "7 Tr 50 500 Td (H) Tj, 50 500 30 30, 1",
        "7 Tr 50 500 Td (-) Tj, 50 520 30 5, 0",
        "7 Tr 50 500 Td (H H) Tj, 100 500 30 30, 1",
        "7 Tr 50 500 Td (H H) Tj, 130 500 30 30, 0",
        // What was printed before moves the letters that cut.
        "50 500 Td (HHHH) Tj 7 Tr (H) Tj, 50 500 30 30, 0",
        "50 500 Td (HHHH) Tj 7 Tr (H) Tj, 170 500 30 30, 1",
        // The way of painting is changed back before the end of the text, as the standard allows.
        "7 Tr 50 500 Td (H) Tj 0 Tr, 200 200 30 30, 0",
        // A space alone leaves nothing to look through.
        "7 Tr 50 500 Td ( ) Tj, 50 500 30 30, 0",
        "7 Tr 50 500 Td, 200 200 30 30, 1"
    })
    void lettersMayCutOffWhatIsDrawnAfterThem(String letters, String rectangle, int seen) {
        String text = "BT /F 40 Tf " + letters + " ET ";
        String picture = "q %3$s 0 0 %4$s %1$s %2$s cm /Im Do Q ".formatted((Object[]) rectangle.split(" "));

        assertDrawn("q " + text + rectangle + " re f " + picture + "Q", seen);
        assertDrawn("q " + rectangle + " re f " + picture + text + "Q", 1);
        assertDrawn("q " + text + "Q " + rectangle + " re f " + picture, 1);
        assertDrawn("q " + text + "Q BT ET ET " + rectangle + " re f " + picture, 1);
        assertDrawn("q " + text + "BT ET Q q " + rectangle + " re f " + picture + "Q", 1);
    }

    private void assertDrawn(String drawing, int seen) {
        PdfPage page = onlyPageOf((document, sheet, content) -> {
            sheet.getResources().put(COSName.getPDFName("F"), font(FontName.HELVETICA));
            sheet.getResources().put(COSName.getPDFName("Im"), TestPdfs.picture(document));
            orders(drawing).on(document, sheet, content);
        });

        assertThat(page.filledRectangles()).as(drawing).hasSize(seen);
        assertThat(page.images()).as(drawing).hasSize(seen);
    }

    // The text has no end, or an end too many: only an end cuts, and once.
    @Test
    void lettersCutOnlyAtTheEndOfTheirText() {
        assertDrawn("BT /F 40 Tf 7 Tr 50 500 Td (H) Tj 200 200 30 30 re f q 30 0 0 30 200 200 cm /Im Do Q", 1);
        assertDrawn("BT /F 40 Tf 7 Tr 50 500 Td (H) Tj BT ET 200 200 30 30 re f q 30 0 0 30 200 200 cm /Im Do Q", 1);
        assertDrawn(
                "q BT /F 40 Tf 7 Tr 50 500 Td (H) Tj ET Q ET 200 200 30 30 re f q 30 0 0 30 200 200 cm /Im Do Q", 1);
    }

    // The same code paints a letter of one font and a sign of another one.
    @Test
    void eachFontHasItsOwnLines() {
        PdfPage page = onlyPageOf((document, sheet, content) -> {
            sheet.getResources().put(COSName.getPDFName("F"), font(FontName.HELVETICA));
            sheet.getResources().put(COSName.getPDFName("Z"), font(FontName.ZAPF_DINGBATS));
            orders("q BT /F 40 Tf 7 Tr 50 500 Td (.) Tj ET Q BT /Z 40 Tf 7 Tr 50 500 Td (.) Tj ET 60 515 10 10 re f")
                    .on(document, sheet, content);
        });

        assertThat(page.filledRectangles()).hasSize(1);
    }

    // The letter is as wide as the font tells, 29 points, and goes from ten points under its line to forty over it.
    @ParameterizedTest
    @CsvSource({
        "60 510 5 5, 1",
        "50 491 5 5, 1",
        "50 484 5 5, 0",
        "77 535 5 4, 1",
        "80 510 5 5, 0",
        "50 541 5 5, 0",
        "44 510 5 5, 0"
    })
    void aLetterWhoseLinesCannotBeReadCutsByItsWholePlace(String rectangle, int seen) {
        PdfPage page = onlyPageOf((document, sheet, content) -> {
            content.setRenderingMode(RenderingMode.NEITHER_CLIP);
            write(content, fontWithBrokenLines(document), 40, Matrix.getTranslateInstance(50, 500), "H");
            orders(rectangle + " re f").on(document, sheet, content);
        });

        assertThat(page.filledRectangles()).hasSize(seen);
    }

    // Such a font has no lines of letters to look through.
    @Test
    void lettersMadeOfDrawingsCutNothing() {
        PdfPage page = onlyPageOf(together(orders("7 Tr"), signOfAFontMadeOfDrawings(), orders("300 300 30 30 re f")));

        assertThat(page.filledRectangles()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "0.01, 1"})
    void whatIsWhollyTransparentIsNotTold(float opacity, int seen) {
        PdfPage page = onlyPageOf((document, sheet, content) -> {
            content.saveGraphicsState();
            content.setGraphicsStateParameters(opacity(opacity));
            image(10, 10, 100, 100).on(document, sheet, content);
            orders("10 10 100 100 re f").on(document, sheet, content);
            content.restoreGraphicsState();
        });

        assertThat(page.images()).hasSize(seen);
        assertThat(page.filledRectangles()).hasSize(seen);
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "0.5, 1"})
    void aGroupThatIsWhollyTransparentIsNotTold(float opacity, int seen) {
        PdfPage page = onlyPageOf((document, sheet, content) -> {
            PDTransparencyGroup group = new PDTransparencyGroup(document);
            group.setBBox(new PDRectangle(0, 0, 200, 200));
            COSDictionary kind = new COSDictionary();
            kind.setItem(COSName.S, COSName.TRANSPARENCY);
            group.getCOSObject().setItem(COSName.GROUP, kind);
            try (var bytes = group.getStream().createOutputStream()) {
                bytes.write("10 10 100 100 re f".getBytes(StandardCharsets.US_ASCII));
            }
            content.setGraphicsStateParameters(opacity(opacity));
            content.drawForm(group);
        });

        assertThat(page.filledRectangles()).hasSize(seen);
    }

    private static PDExtendedGraphicsState opacity(float share) {
        PDExtendedGraphicsState state = new PDExtendedGraphicsState();
        state.setNonStrokingAlphaConstant(share);
        return state;
    }

    // Units and addresses the file names once for all.

    @ParameterizedTest
    @CsvSource({"0, 800, 1200, 20, 1080, 60, 80, 100, 176", "90, 1200, 800, 40, 20, 80, 60, 1000, 100"})
    void aPageInLargerUnitsIsCountedInPoints(
            int turn,
            float width,
            float height,
            float left,
            float top,
            float placeWidth,
            float placeHeight,
            float wordLeft,
            float wordTop) {
        Path file = changedPdf(
                folder,
                document -> {
                    document.getPage(0).setUserUnit(2);
                    document.getPage(0).setRotation(turn);
                },
                together(orders("10 20 30 40 re f"), image(10, 20, 30, 40), text("word")));

        PdfPage page = read(file).pages().getFirst();
        PdfWord word = page.lines().getFirst().words().getFirst();

        assertThat(page.width()).isEqualTo(width);
        assertThat(page.height()).isEqualTo(height);
        assertPlace(page.filledRectangles().getFirst().place(), left, top, placeWidth, placeHeight);
        assertPlace(page.images().getFirst(), left, top, placeWidth, placeHeight);
        assertThat(word.font().size()).isEqualTo(24);
        assertThat(word.place().left()).isCloseTo(wordLeft, within(CLOSE));
        assertThat(word.place().top()).isCloseTo(wordTop, within(CLOSE));
    }

    @Test
    void anEmptyAddressIsNoLinkAlsoWithACommonBeginning() {
        Path file = changedPdf(
                folder, commonBeginning("https://example.org/"), link(" ", new PDRectangle(50, 480, 100, 20)));

        assertThat(read(file).pages().getFirst().links()).isEmpty();
    }

    // How they are joined is checked by LinkAddressTest.
    @ParameterizedTest
    @CsvSource({
        "https://example.org/books/, ../unit1.pdf, https://example.org/unit1.pdf",
        "'https://example.org/\0books/', 'unit\0001.pdf', https://example.org/books/unit1.pdf",
        ", unit1.pdf, unit1.pdf",
        ", https://example.org/a b, https://example.org/a b"
    })
    void anAddressIsJoinedToTheBeginningTheFileNamesForAll(String base, String address, String whole) {
        Path file = changedPdf(folder, commonBeginning(base), link(address, new PDRectangle(50, 480, 100, 20)));

        assertThat(read(file).pages().getFirst().links().getFirst().address()).isEqualTo(whole);
    }
}
