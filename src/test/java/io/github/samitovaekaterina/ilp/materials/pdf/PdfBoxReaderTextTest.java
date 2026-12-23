package io.github.samitovaekaterina.ilp.materials.pdf;

import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.PAGE;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.actualText;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.changedPdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.font;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.fontWhereZMeans;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.link;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.orders;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.text;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.textInAFont;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.together;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.write;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.Drawing;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.apache.pdfbox.util.Matrix;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class PdfBoxReaderTextTest extends PdfReadingTestBase {

    // The zero character: the database accepts it neither in a text nor in JSON.

    @Test
    void theZeroCharacterIsTakenOutOfAWord() {
        PdfPage page = onlyPageOf((document, sheet, content) -> {
            PDFont zero = fontWhereZMeans(document, "\u0000");
            write(content, zero, 12, Matrix.getTranslateInstance(50, 500), "goZne");
        });

        assertThat(textsOf(page)).containsExactly("gone");
    }

    @Test
    void theZeroCharacterIsTakenOutOfTheAddressOfALink() {
        PdfPage page = onlyPageOf(link("https://example.org/\u0000lesson", new PDRectangle(50, 480, 100, 20)));

        assertThat(page.links()).extracting(PdfLink::address).containsExactly("https://example.org/lesson");
    }

    @ParameterizedTest
    @MethodSource("invisibleTexts")
    void aPageWithNothingButInvisibleCharactersIsAPageWithoutText(String invisible) {
        Path file = pdf(folder, (document, sheet, content) -> {
            PDFont font = fontWhereZMeans(document, invisible);
            write(content, font, 12, Matrix.getTranslateInstance(50, 500), "ZZZ");
        });

        assertThat(reader.inspect(file, 30)).isEqualTo(new PdfInspection(1, false));
        assertThat(read(file).pages().getFirst().hasText()).isFalse();
    }

    private static Stream<String> invisibleTexts() {
        // The zero character, a tab, a space that does not break a line and a space without a width.
        return Stream.of("\u0000", "\t", "\u00A0", "\u200B");
    }

    // Words: the text, the place and the font.

    @Test
    void aWordStandsWhereItWasPutCountedFromTheUpperLeftCorner() throws IOException {
        PdfWord word = onlyWordOf(text("Lesson", FontName.HELVETICA, 12, 50, 500));

        float width = font(FontName.HELVETICA).getStringWidth("Lesson") / 1000 * 12;
        assertThat(word.text()).isEqualTo("Lesson");
        assertPlace(word.place(), 50, 600 - 500 - 12, width, 12);
    }

    @Test
    void theWordsOfALineAreSplitAtTheSpacesOfTheText() throws IOException {
        PdfPage page = onlyPageOf(text("Fill in  gaps", FontName.HELVETICA, 10, 40, 300));

        PdfLine line = page.lines().getFirst();
        float start = font(FontName.HELVETICA).getStringWidth("Fill ") / 1000 * 10;
        float width = font(FontName.HELVETICA).getStringWidth("in") / 1000 * 10;
        assertThat(page.lines()).hasSize(1);
        assertThat(line.words()).extracting(PdfWord::text).containsExactly("Fill", "in", "gaps");
        assertPlace(line.words().get(1).place(), 40 + start, 290, width, 10);
        assertThat(line.text()).isEqualTo("Fill in gaps");
    }

    @Test
    void wordsWithoutASpaceBetweenThemAreSplitByTheGap() {
        PdfPage page = onlyPageOf(together(
                text("left", FontName.HELVETICA, 12, 50, 500), text("right", FontName.HELVETICA, 12, 200, 500)));

        assertThat(page.lines()).singleElement().extracting(PdfLine::text).isEqualTo("left right");
    }

    @Test
    void theLinesOfAPageGoDownWhateverTheOrderInTheFile() {
        PdfPage page = onlyPageOf(together(
                text("third", FontName.HELVETICA, 12, 50, 300),
                text("first", FontName.HELVETICA, 12, 50, 500),
                text("second", FontName.HELVETICA, 12, 50, 484)));

        assertThat(page.lines()).extracting(PdfLine::text).containsExactly("first", "second", "third");
    }

    @Test
    void theLinesGoDownAlsoWhenTheFileNamesAnotherOrderForItsColumns() {
        Path file = changedPdf(
                folder,
                TestPdfs::readTheLowerPartFirst,
                together(
                        text("upper", FontName.HELVETICA, 12, 50, 500),
                        text("lower", FontName.HELVETICA, 12, 50, 100),
                        text("last", FontName.HELVETICA, 12, 50, 80)));

        assertThat(read(file).pages().getFirst().lines())
                .extracting(PdfLine::text)
                .containsExactly("upper", "lower", "last");
    }

    @Test
    void thePlaceOfALineHoldsAllItsWords() {
        PdfPage page = onlyPageOf(together(
                text("big", FontName.HELVETICA, 20, 50, 500), text("small", FontName.HELVETICA, 10, 200, 500)));

        PdfLine line = page.lines().getFirst();
        PdfRect last = line.words().getLast().place();
        assertPlace(line.place(), 50, 80, last.left() + last.width() - 50, 20);
    }

    @Test
    void aLigatureIsReadAsItsLetters() {
        PdfWord word = onlyWordOf((document, sheet, content) -> {
            PDFont ligature = fontWhereZMeans(document, "\uFB01");
            write(content, ligature, 12, Matrix.getTranslateInstance(50, 500), "Znish");
        });

        assertThat(word.text()).isEqualTo("finish");
    }

    @Test
    void anInvisibleHyphenInsideAWordDoesNotSplitIt() {
        PdfWord word = onlyWordOf((document, sheet, content) -> {
            PDFont hyphen = fontWhereZMeans(document, "\u00AD");
            write(content, hyphen, 12, Matrix.getTranslateInstance(50, 500), "lesZson");
        });

        assertThat(word.text()).isEqualTo("les\u00ADson");
    }

    @Test
    void theTextThatTheFileGivesInsteadOfItsSignsBelongsToOneWord() {
        PdfWord word = onlyWordOf((document, sheet, content) -> {
            content.beginMarkedContent(COSName.getPDFName("Span"), actualText("whole"));
            write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(50, 500), "wh-le");
            content.endMarkedContent();
        });

        assertThat(word.text()).isEqualTo("whole");
        assertThat(word.place().width()).isGreaterThan(25);
    }

    @ParameterizedTest
    @CsvSource({
        "HELVETICA, 12, false, false",
        "HELVETICA_BOLD, 12, true, false",
        "HELVETICA_OBLIQUE, 18.5, false, true",
        "HELVETICA_BOLD_OBLIQUE, 18.5, true, true",
        "TIMES_ITALIC, 9, false, true",
        "TIMES_BOLD_ITALIC, 9, true, true"
    })
    void theFontOfAWordIsKnownByItsName(FontName name, float size, boolean bold, boolean italic) {
        PdfWord word = onlyWordOf(text("word", name, size, 50, 400));

        assertThat(word.font()).isEqualTo(new PdfFont(bold, italic, size));
    }

    @ParameterizedTest
    @CsvSource({
        "Lato-Bold, true, false",
        "opensans-semibold, true, false",
        "Lato-Black, true, false",
        "Avenir-Heavy, true, false",
        "FranklinGothic-Demi, true, false",
        "FranklinGothic-DEMI, true, false",
        "NotoSansCJKjp-DemiLight, false, false",
        "segoeui-demilight, false, false",
        "Lato-BLACK, true, false",
        "lato-black, true, false",
        "LatoBlackItalic, true, true",
        "Lato-Blackitalic, true, true",
        "Montserrat-extrablack, true, false",
        "AvenirITCHeavy, true, false",
        "Avenir Heavy, true, false",
        "BlackadderITC-Regular, false, false",
        "BLACKADDER, false, false",
        "Lato-Italic, false, true",
        "DejaVuSans-Oblique, false, true",
        "Academic, false, false",
        "BOLDAB+Lato-Regular, false, false"
    })
    void theWordsOfTheNameOfAFontAreTold(String name, boolean bold, boolean italic) {
        PdfWord word = onlyWordOf(textInAFont(name, descriptor -> {}));

        assertThat(word.font()).isEqualTo(new PdfFont(bold, italic, 12));
    }

    @Test
    void aTextOfSeveralWordsGivenInsteadOfSignsIsDividedIntoWords() {
        List<PdfWord> words = onlyPageOf(actualTextOver("one two", "one two"))
                .lines()
                .getFirst()
                .words();

        assertThat(words).extracting(PdfWord::text).containsExactly("one", "two");
        assertPlace(words.get(0).place(), 50, 88, 20.02f, 12);
        assertPlace(words.get(1).place(), 73.35f, 88, 18.67f, 12);
    }

    @Test
    void wordsGivenInsteadOfSignsWithAGapBetweenThemReachBeyondTheGap() {
        List<PdfWord> words = onlyPageOf((document, sheet, content) -> {
                    content.beginMarkedContent(COSName.getPDFName("Span"), actualText("one two"));
                    write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(50, 500), "one");
                    write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(150, 500), "two");
                    content.endMarkedContent();
                    write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(250, 500), "after");
                })
                .lines()
                .getFirst()
                .words();

        assertThat(words).extracting(PdfWord::text).containsExactly("one", "two", "after");
        assertThat(words.get(0).place().left()).isCloseTo(50, within(CLOSE));
        assertThat(words.get(0).place().width()).isLessThan(20);
        assertThat(words.get(1).place().left()).isBetween(150f, 154f);
        assertThat(words.get(1).place().left() + words.get(1).place().width()).isCloseTo(168.67f, within(CLOSE));
    }

    @Test
    void anAccentWrittenWithASpaceBeforeItDoesNotDivideAWord() {
        PdfWord word = onlyWordOf((document, sheet, content) -> {
            PDType1Font accent = TestPdfs.fontWhereZMeans(document, " \u0301");
            content.beginText();
            content.newLineAtOffset(50, 500);
            content.setFont(font(FontName.HELVETICA), 12);
            content.showText("cafe");
            content.setFont(accent, 12);
            content.showText("Z");
            content.setFont(font(FontName.HELVETICA), 12);
            content.showText("teria");
            content.endText();
        });

        assertThat(word.text()).isEqualTo("cafe \u0301teria");
    }

    @Test
    @Timeout(30)
    void aNameOfAFontAsLongAsAFileIsLookedAtOnceAndNotForEveryLetter() {
        Path file = pdf(folder, (document, sheet, content) -> {
            PDType1Font font = font(FontName.HELVETICA);
            font.getCOSObject().setName(COSName.BASE_FONT, "aB".repeat(20_000));
            write(content, font, 12, Matrix.getTranslateInstance(50, 500), "n".repeat(100_000));
        });

        assertThat(reader.inspect(file, 30).hasText()).isTrue();
    }

    @Test
    void wordsGivenInsteadOfOneSignShareItsPlace() {
        // Eight characters over one sign: three for each word and two between them.
        List<PdfWord> words =
                onlyPageOf(actualTextOver("one  two", "W")).lines().getFirst().words();

        float eighth = 0.944f * 12 / 8;
        assertThat(words).extracting(PdfWord::text).containsExactly("one", "two");
        assertPlace(words.get(0).place(), 50, 88, 3 * eighth, 12);
        assertPlace(words.get(1).place(), 50 + 5 * eighth, 88, 3 * eighth, 12);
    }

    @Test
    void aTextGivenInsteadOfOneSignHasTheMeasureOfThePageToo() {
        // The sign itself counts as well.
        Path most = pdf(folder, actualTextOver("n ".repeat(49_999) + "n", "n"));
        Path tooMany = pdf(folder, actualTextOver("n ".repeat(50_000), "n"));

        assertThat(reader.inspect(most, 30).hasText()).isTrue();
        assertRefused(tooMany, UnreadablePdfException.class);
    }

    @Test
    void aWordGivenInsteadOfSignsMayEndInTheMiddleOfASign() {
        // Five characters over two signs: the first word takes one sign and a fifth of the next.
        List<PdfWord> words =
                onlyPageOf(actualTextOver("abc d", "nn")).lines().getFirst().words();

        float sign = 0.556f * 12;
        assertPlace(words.get(0).place(), 50, 88, 1.2f * sign, 12);
        assertPlace(words.get(1).place(), 50 + 1.6f * sign, 88, 0.4f * sign, 12);
    }

    @Test
    void signsUnderAShortTextGivenInsteadOfThemAreCountedOneByOne() {
        Path most = pdf(folder, actualTextOver("a", "n".repeat(99_999)));
        Path tooMany = pdf(folder, actualTextOver("a", "n".repeat(100_000)));

        assertThat(reader.inspect(most, 30).hasText()).isTrue();
        assertRefused(tooMany, UnreadablePdfException.class);
    }

    @Test
    void wordsGivenInsteadOfSignsOfALineThatGoesUpFollowTheLine() {
        // Three characters and a space and three more over two signs: the first word ends inside the first sign.
        List<PdfWord> words = onlyPageOf((document, sheet, content) -> {
                    content.beginMarkedContent(COSName.getPDFName("Span"), actualText("one two"));
                    write(content, font(FontName.HELVETICA), 12, new Matrix(0, 1, -1, 0, 100, 50), "nn");
                    content.endMarkedContent();
                })
                .lines()
                .getFirst()
                .words();

        float seventh = 2 * 0.556f * 12 / 7;
        assertThat(words).extracting(PdfWord::text).containsExactly("one", "two");
        assertPlace(words.get(0).place(), 88, 550 - 3 * seventh, 12, 3 * seventh);
        assertPlace(words.get(1).place(), 88, 550 - 7 * seventh, 12, 3 * seventh);
    }

    private static Drawing actualTextOver(String text, String signs) {
        return (document, sheet, content) -> {
            content.beginMarkedContent(COSName.getPDFName("Span"), actualText(text));
            write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(50, 500), signs);
            content.endMarkedContent();
        };
    }

    @Test
    void aFontIsBoldByItsMarkOrByItsWeightFromSixHundred() {
        assertThat(onlyWordOf(textInAFont("Plain", descriptor -> descriptor.setForceBold(true)))
                        .font()
                        .bold())
                .isTrue();
        assertThat(onlyWordOf(textInAFont("Plain", descriptor -> descriptor.setFontWeight(600)))
                        .font()
                        .bold())
                .isTrue();
        assertThat(onlyWordOf(textInAFont("Plain", descriptor -> descriptor.setFontWeight(599)))
                        .font()
                        .bold())
                .isFalse();
    }

    @Test
    void aFontIsItalicByItsMarkOrByItsAngle() {
        assertThat(onlyWordOf(textInAFont("Plain", descriptor -> descriptor.setItalic(true)))
                        .font()
                        .italic())
                .isTrue();
        assertThat(onlyWordOf(textInAFont("Plain", descriptor -> descriptor.setItalicAngle(-12)))
                        .font()
                        .italic())
                .isTrue();
    }

    @ParameterizedTest
    @EnumSource(RenderingMode.class)
    void aWordFilledAndOutlinedIsBold(RenderingMode mode) {
        PdfWord word = onlyWordOf((document, sheet, content) -> {
            content.setRenderingMode(mode);
            write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(50, 500), "word");
        });

        assertThat(word.font().bold())
                .isEqualTo(mode == RenderingMode.FILL_STROKE || mode == RenderingMode.FILL_STROKE_CLIP);
    }

    @Test
    void aSlantedWordIsItalicAndKeepsItsSize() {
        PdfWord word = onlyWordOf((document, sheet, content) ->
                write(content, font(FontName.HELVETICA), 12, new Matrix(1, 0, 0.1875f, 1, 50, 500), "word"));

        assertThat(word.font()).isEqualTo(new PdfFont(false, true, 12));
    }

    @Test
    void aWordWrittenUpwardsIsItalicWhenItLeans() {
        PdfWord word = onlyWordOf((document, sheet, content) ->
                write(content, font(FontName.HELVETICA), 12, new Matrix(0, 1, -1, 0.25f, 100, 300), "word"));

        assertThat(word.font()).isEqualTo(new PdfFont(false, true, 12));
    }

    @Test
    void aWordThatLeansALittleOrToTheLeftIsNotItalic() {
        Drawing little = (document, sheet, content) ->
                write(content, font(FontName.HELVETICA), 12, new Matrix(1, 0, 0.125f, 1, 50, 500), "word");
        Drawing left = (document, sheet, content) ->
                write(content, font(FontName.HELVETICA), 12, new Matrix(1, 0, -0.21f, 1, 50, 500), "word");

        assertThat(onlyWordOf(little).font().italic()).isFalse();
        assertThat(onlyWordOf(left).font().italic()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void theTextInsideAPartOfThePageIsReadToo(boolean withItsOwnTransparency) {
        Path file = changedPdf(
                folder,
                document -> {
                    PDFormXObject part = new PDFormXObject(document);
                    part.setBBox(PAGE);
                    part.setResources(new PDResources());
                    part.getResources().put(COSName.getPDFName("F"), font(FontName.HELVETICA));
                    try (OutputStream bytes = part.getStream().createOutputStream()) {
                        bytes.write("BT /F 12 Tf 50 500 Td (Lesson) Tj ET".getBytes(StandardCharsets.US_ASCII));
                    }
                    if (withItsOwnTransparency) {
                        COSDictionary group = new COSDictionary();
                        group.setItem(COSName.S, COSName.TRANSPARENCY);
                        part.getCOSObject().setItem(COSName.GROUP, group);
                    }
                    document.getPage(0).getResources().put(COSName.getPDFName("Part"), part);
                },
                orders("/Part Do"));

        assertThat(textsOf(read(file).pages().getFirst())).containsExactly("Lesson");
    }

    @Test
    void aWordRaisedOverItsLineKeepsItsHeight() {
        PdfWord word = onlyWordOf(together(orders("5 Ts"), text("word", FontName.HELVETICA, 8, 50, 500)));

        assertPlace(word.place(), 50, 600 - 505 - 8, word.place().width(), 8);
        assertThat(word.place().width()).isGreaterThan(8);
    }

    @Test
    void theSizeIsTheOneOnThePageAndNotTheOneNamedInTheFile() {
        PdfWord word = onlyWordOf((document, sheet, content) -> {
            content.transform(Matrix.getScaleInstance(0.5f, 0.5f));
            write(content, font(FontName.HELVETICA), 1, new Matrix(28, 0, 0, 28, 100, 1000), "word");
        });

        assertThat(word.font().size()).isEqualTo(14);
        assertPlace(word.place(), 50, 600 - 500 - 14, word.place().width(), 14);
    }

    @Test
    void theFontOfAWordIsTheOneOfMostOfItsLetters() {
        PdfWord word = onlyWordOf((document, sheet, content) -> {
            content.beginText();
            content.newLineAtOffset(50, 500);
            content.setFont(font(FontName.HELVETICA), 12);
            content.showText("a");
            content.setFont(font(FontName.HELVETICA_BOLD), 12);
            content.showText("bout");
            content.endText();
        });

        assertThat(word.text()).isEqualTo("about");
        assertThat(word.font().bold()).isTrue();
    }

    @Test
    void aWordWrittenUpwardsHasItsPlaceOnThePageAsItIsSeen() throws IOException {
        PdfWord word = onlyWordOf((document, sheet, content) ->
                write(content, font(FontName.HELVETICA), 12, new Matrix(0, 1, -1, 0, 100, 300), "word"));

        float length = font(FontName.HELVETICA).getStringWidth("word") / 1000 * 12;
        assertPlace(word.place(), 100 - 12, 600 - 300 - length, 12, length);
        assertThat(word.font().size()).isEqualTo(12);
    }
}
