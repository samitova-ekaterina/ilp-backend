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
import static org.junit.jupiter.api.Assertions.assertTimeout;

import io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.Drawing;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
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

        assertThat(reader.inspect(file, 30, () -> true)).isEqualTo(new PdfInspection(1, false));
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
        "NotoSansCJKjp-Demi_Light, false, false",
        "NotoSansCJKjp-Demi.LightItalic, false, true",
        "NotoSansCJKjp Demi  Light, false, false",
        "Gothic-DemiHighlight, true, false",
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
        "Humboldt-Regular, false, false",
        "Humboldt-Bold, true, false",
        "ArialBoldMT, true, false",
        "arialbold, true, false",
        "arial-bolditalicmt, true, true",
        "opensans-boldital, true, true",
        "SourceSans-Boldit, true, true",
        "alegreya-boldsc, true, false",
        "helvetica-boldobl, true, true",
        "ptsans-boldwebfont, true, false",
        "gill-boldextracond, true, false",
        "Boldface, true, false",
        "Italics, false, true",
        "digital-regular, false, false",
        "Italica-Regular, false, false",
        "Italica-Italic, false, true",
        "Obliques-Regular, false, false",
        "Obliques-Oblique, false, true",
        "SourceSans-BoldIt, true, true",
        "SourceSans-BoldItMT, true, true",
        "opensans-BoldItal, true, true",
        "helvetica-BoldObl, true, true",
        "MinionPro-It, false, true",
        "Exit-Regular, false, false",
        "Kobold-Regular, false, false",
        "Kobold-Bold, true, false",
        "ABCDEE+Kobold-Regular, false, false",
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

    // The signs have the same letters, so each word lies where its own letters are painted.
    @ParameterizedTest
    @ValueSource(strings = {"one two", "one  two", "one     two", " one two "})
    void wordsGivenInsteadOfTheSameWordsHaveTheirOwnPlaces(String given) {
        List<PdfWord> words = onlyPageOf((document, sheet, content) -> {
                    content.beginMarkedContent(COSName.getPDFName("Span"), actualText(given));
                    write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(50, 500), "one");
                    write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(150, 500), "two");
                    content.endMarkedContent();
                    write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(250, 500), "after");
                })
                .lines()
                .getFirst()
                .words();

        assertThat(words).extracting(PdfWord::text).containsExactly("one", "two", "after");
        assertPlace(words.get(0).place(), 50, 88, 20.016f, 12);
        assertPlace(words.get(1).place(), 150, 88, 18.672f, 12);
    }

    // The sign for "fi" given instead of two letters does not move the word after it.
    @ParameterizedTest
    @CsvSource({"fi B, \uFB01 B", "fi B, fi B", "ffi B, \uFB03 B", "B fi, B \uFB01"})
    void aSignForSeveralLettersMovesNoWord(String painted, String given) {
        List<PdfWord> own = wordsOf(text(painted, FontName.HELVETICA, 12, 50, 500));
        List<PdfWord> words = wordsOf(actualTextOver(given, painted));

        assertThat(words).isEqualTo(own).hasSize(2);
    }

    // The words of another text are spread over the signs, for nobody says where each of them is.
    @Test
    void anotherTextIsSpreadOverTheSignsEvenly() {
        List<PdfWord> words = wordsOf(actualTextOver("one two", "nnnnnnn"));

        assertPlace(words.get(0).place(), 50, 88, 20.016f, 12);
        assertPlace(words.get(1).place(), 76.688f, 88, 20.016f, 12);
    }

    // Only the first sign brings the given text, and the sign after the last one stands beside it.
    @ParameterizedTest
    @CsvSource({
        "ab cd, '(nn nn) Tj EMC (, next) Tj', 'ab cd, next'",
        "ab cd, (ab cd) Tj EMC (ing) Tj, ab cding",
        "ab cd, (nn nn) Tj EMC ( ing) Tj, ab cd ing",
        "'ab cd ', (nn nn) Tj EMC (ing) Tj, ab cd ing"
    })
    void whatStandsRightAfterAGivenTextGoesOnWithItsLastWord(String given, String signs, String told) {
        List<PdfWord> words = wordsOf(
                inHelvetica("BT /F 12 Tf 50 500 Td /Span << /ActualText (" + given + ") >> BDC " + signs + " ET"));

        assertThat(words).extracting(PdfWord::text).containsExactly(told.split(" "));
    }

    // The signs of the given text are painted from the last to the first, or an accent before its letter.
    @ParameterizedTest
    @CsvSource({
        "word, 84 (c) 77 (b) 70 (a), aa word bb",
        "word, 70 (a) 77 (b) 84 (c), aa word bb",
        "\u00E9, 71 (') 70 (e), aa \u00E9 bb",
        "wo rd, 84 (c) 77 (b) 70 (a), aa wo rd bb"
    })
    void aGivenTextStandsApartFromItsNeighboursWhateverTheOrderOfItsSigns(String given, String signs, String told) {
        String painted = signs.replaceAll("(\\d+) (\\(.\\))", "BT /F 12 Tf $1 500 Td $2 Tj ET");
        List<PdfWord> words = wordsOf((document, sheet, content) -> {
            sheet.getResources().put(COSName.getPDFName("F"), font(FontName.HELVETICA));
            orders("BT /F 12 Tf 50 500 Td (aa) Tj ET").on(document, sheet, content);
            content.beginMarkedContent(COSName.getPDFName("Span"), actualText(given));
            orders(painted).on(document, sheet, content);
            content.endMarkedContent();
            orders("BT /F 12 Tf 110 500 Td (bb) Tj ET").on(document, sheet, content);
        });

        assertThat(words).extracting(PdfWord::text).containsExactly(told.split(" "));
    }

    @Test
    void aTextGivenInsteadOfSpacesStandsInTheirPlace() {
        PdfWord word = onlyWordOf(inHelvetica("BT /F 12 Tf 50 500 Td /Span << /ActualText (I) >> BDC (   ) Tj EMC ET"));

        assertPlace(word.place(), 50, 88, 10.008f, 12);
    }

    // The space between the painted words stands for the one between the given words.
    @Test
    void anotherTextWithTheSameSpacesHasTheSamePlaces() {
        List<PdfWord> words = wordsOf(actualTextOver("one two", "nnn nnn"));

        assertPlace(words.get(0).place(), 50, 88, 20.016f, 12);
        assertPlace(words.get(1).place(), 73.352f, 88, 20.016f, 12);
    }

    // The mark of a language inside the replaced word, around the whole of it, one sign, its end or nothing.
    @ParameterizedTest
    @ValueSource(
            strings = {
                "[(wh-le) Tj]",
                "(wh) Tj [(-) Tj] (le) Tj",
                "(wh-) Tj [(le) Tj]",
                "[(wh) Tj] (-le) Tj",
                "[] (wh-le) Tj",
                "(wh-le) Tj [[]]",
                "[[(wh-le) Tj]]",
                "[(wh) Tj] [(-le) Tj]"
            })
    void aMarkInsideAReplacedWordLeavesTheWord(String signs) {
        String marked = signs.replace("[", "/Span << /Lang (en) >> BDC ").replace("]", " EMC");
        List<PdfWord> words = wordsOf(together(
                text("before", FontName.HELVETICA, 12, 10, 500),
                inHelvetica("BT /F 12 Tf 60 500 Td /Span << /ActualText (whole) >> BDC " + marked + " EMC ET"),
                text("after", FontName.HELVETICA, 12, 150, 500)));

        assertThat(words).extracting(PdfWord::text).containsExactly("before", "whole", "after");
    }

    @Test
    void aMarkAroundAReplacedWordAndATextInsideAnotherOneChangeNothing() {
        assertThat(wordsOf(inHelvetica("BT /F 12 Tf 60 500 Td /P << /Lang (en) >> BDC (see ) Tj"
                        + " /Span << /ActualText (whole) >> BDC /Span << /ActualText (no) >> BDC (wh-le) Tj EMC EMC"
                        + " ( end) Tj EMC ET")))
                .extracting(PdfWord::text)
                .containsExactly("see", "whole", "end");
    }

    // The end is missing: nobody knows how far the given text goes, and the page must not be lost.
    @Test
    void aGivenTextWithoutItsEndIsNotTaken() {
        assertThat(wordsOf(inHelvetica("BT /F 12 Tf 60 500 Td /Span << /ActualText (whole) >> BDC (one two) Tj"
                        + " 0 -20 Td /P << /Lang (en) >> BDC (three) Tj EMC ET")))
                .extracting(PdfWord::text)
                .containsExactly("one", "two", "three");
    }

    @Test
    void aGivenTextWithoutItsEndInADrawnPartEndsWithThePart() {
        Drawing part = (document, sheet, content) -> content.drawForm(
                TestPdfs.form(document, "BT /F 12 Tf 60 500 Td /Span << /ActualText (whole) >> BDC (wh-le) Tj ET"));

        assertThat(wordsOf(together(part, text("after", FontName.HELVETICA, 12, 150, 500))))
                .extracting(PdfWord::text)
                .containsExactly("whole", "after");
    }

    // An end too many in a drawn part does not end the text the page gives.
    @Test
    void anEndTooManyInADrawnPartEndsNothingOfThePage() {
        assertThat(wordsOf((document, sheet, content) -> {
                    content.beginMarkedContent(COSName.getPDFName("Span"), actualText("whole"));
                    content.drawForm(TestPdfs.form(document, "BT /F 12 Tf 60 500 Td (wh) Tj EMC (-le) Tj ET"));
                    content.endMarkedContent();
                }))
                .extracting(PdfWord::text)
                .containsExactly("whole");
    }

    // A letter drawn by lines or as a picture, with its text beside it.
    @ParameterizedTest
    @CsvSource({
        "50 500 2 12 re f, 50, 88, 2, 12",
        "50 500 m 50 512 l S, 50, 88, 1, 12",
        "50 500 m 62 500 l S, 50, 99, 12, 1",
        "50 500 l 50 512 l S, 50, 88, 1, 12",
        "50 500 m 50 512 l 200 500 m S, 50, 88, 1, 12",
        "50 500 2 12 re 60 500 2 20 re f, 50, 80, 12, 20",
        "50 500 2 12 re 60 500 2 20 re n 70 500 2 12 re f, 70, 88, 2, 12",
        "50 500 2 12 re W n 50 500 1 6 re f, 50, 94, 1, 6",
        "50 500 m 60 500 l 60 520 l h S, 50, 80, 10, 20",
        "50 500 m 60 500 l 60 520 7 l h S, 50, 80, 10, 20",
        "50 500 m 50 505 60 510 60 520 c 40 500 l B*, 40, 80, 20, 20",
        "50 500 m 55 510 60 520 v b, 50, 80, 10, 20",
        "50 500 m 55 510 60 520 y F, 50, 80, 10, 20",
        "2 0 0 2 0 0 cm 50 200 5 10 re f, 100, 180, 10, 20",
        "q 20 0 0 30 50 500 cm /Im Do Q, 50, 70, 20, 30",
        "50 500 2 12 re f q 20 0 0 30 100 500 cm /Im Do Q, 50, 70, 70, 30",
        "q 20 0 0 30 50 500 cm BI /W 1 /H 1 /BPC 8 /CS /G ID x EI Q, 50, 70, 20, 30"
    })
    void aLetterThatIsDrawnIsReadByTheTextTheFileGives(
            String drawing, float left, float top, float width, float height) {
        Drawing letter = withAPicture("/Span << /ActualText (I) >> BDC " + drawing + " EMC");
        PdfWord word = onlyWordOf(letter);

        assertThat(reader.inspect(pdf(folder, letter), 30, () -> true).hasText())
                .isTrue();
        assertThat(word.text()).isEqualTo("I");
        assertPlace(word.place(), left, top, width, height);
        assertThat(word.font()).isEqualTo(new PdfFont(false, false, height));
    }

    // The word "can" is printed at 75, and the letter is drawn beside it or in it.
    @ParameterizedTest
    @CsvSource({
        "I can, BAR 50 WORD, I 50 2|can 75 19.34",
        "I can, WORD BAR 50, I 50 2|can 75 19.34",
        "I can, PICTURE 50 WORD, I 50 20|can 75 19.34",
        "can I, WORD BAR 150, can 75 19.34|I 150 2",
        "can I, BAR 150 WORD, can 75 19.34|I 150 2",
        "I can I, WORD BAR 150 BAR 50, I 50 2|can 75 19.34|I 150 2",
        "I l can, BAR 50 BAR 60 WORD, I 50 2|l 60 2|can 75 19.34",
        "do can, BAR 50 BAR 53 BAR 56 WORD, do 50 8|can 75 19.34",
        // Two strokes of one letter: they touch or stand over each other.
        "ab cd can ef gh, BAR 40 BAR 60 WORD BAR 110 BAR 150, ab 40 2|cd 60 2|can 75 19.34|ef 110 2|gh 150 2",
        "l i can, BAR 40 BAR 50 BAR 52 WORD, l 40 2|i 50 4|can 75 19.34",
        "l i can, BAR 40 BAR 50 BAR 51 WORD, l 40 2|i 50 3|can 75 19.34",
        "do it can, BAR 40 BAR 60 WORD, do 40 2|it 60 2|can 75 19.34",
        "Ican, BAR 70 WORD, Ican 70 24.34",
        "canI, WORD BAR 97, canI 75 24",
        // One space may be printed anywhere.
        "I, BLANK BAR 50, I 50 2",
        "I, BAR 50 BLANK, I 50 2",
        "I I, BAR 50 BAR 150, I 50 2|I 150 2",
        "I    I, BAR 150 BAR 50, I 50 2|I 150 2",
        "I I, BARS, I 50 2|I 150 2",
        // A background, a line through the word and one under it are no letters.
        "can, FRAME WORD, can 75 19.34",
        "can, WORD LINE, can 75 19.34",
        "I can, FRAME BAR 50 WORD, I 50 2|can 75 19.34",
        "I can, BAR 50 WORD LINE, I 50 2|can 75 19.34",
        "I can, UNDER BAR 50 WORD, I 50 2|can 75 19.34",
        // A line under the text, a picture beside it and one far away are not the full stop that is missing.
        "can., WORD RULE, can. 75 19.34",
        "can., WORD FAR, can. 75 19.34",
        "can., WORD HIGH, can. 75 19.34",
        "can., WORD DOT, can. 75 23",
        "can., WORD LONG, can. 75 19.34",
        "can., WORD DASH, can. 75 69",
        "can.., WORD LONG, can.. 75 70",
        // A line for an answer and a dash are as long as they are drawn.
        "can _, WORD ANSWER, can 75 19.34|_ 100 250",
        "can ___, WORD ANSWER, can 75 19.34|___ 100 250",
        "can -, WORD ANSWER, can 75 19.34|- 100 250",
        "can _., WORD ANSWER, can 75 9.34|_. 87.67 6.67",
        // Each printed letter stands where it is painted, however many letters are drawn before it.
        "I can I n x, BAR 50 WORD BAR 105 BAR 110 OTHER, I 50 2|can 75 19.34|I 105 2|n 110 2|x 150 6",
        // Nobody says what stands for what: the text is spread over the printed letters.
        "we can, BAR 50 WORD OTHER, we 75 8.22|can 87.67 68.33"
    })
    void printedAndDrawnLettersOfOneTextKeepTheirPlaces(String given, String drawing, String told) {
        String orders = drawing.replace("WORD", "BT /F 12 Tf 75 500 Td (can) Tj ET")
                .replace("OTHER", "BT /F 12 Tf 150 500 Td (x) Tj ET")
                .replace("BLANK", "BT /F 12 Tf 75 500 Td ( ) Tj ET")
                .replace("BARS", "50 500 2 12 re 150 500 2 12 re f")
                .replace("UNDER", "40 497 80 1 re f")
                .replace("RULE", "75 493 200 1 re f")
                .replace("FAR", "96 100 2 2 re f")
                .replace("HIGH", "96 460 40 61 re f")
                .replace("ANSWER", "100 500 250 1 re f")
                .replace("LONG", "96 500 49 1 re f")
                .replace("DASH", "96 500 48 1 re f")
                .replace("DOT", "96 500 2 60 re f")
                .replaceAll("BAR (\\d+)", "$1 500 2 12 re f")
                .replaceAll("PICTURE (\\d+)", "q 20 0 0 12 $1 500 cm /Im Do Q")
                .replace("FRAME", "40 495 80 20 re f")
                .replace("LINE", "75 498 m 95.7 498 l S");

        assertThat(wordsOf(together(
                        fontF(), withAPicture("/Span << /ActualText (" + given + ") >> BDC " + orders + " EMC"))))
                .extracting(word -> word.text() + " " + rounded(word.place().left()) + " "
                        + rounded(word.place().width()))
                .containsExactly(told.split("\\|"));
    }

    private static String rounded(float number) {
        return BigDecimal.valueOf(number)
                .setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString();
    }

    private static Drawing fontF() {
        return (document, sheet, content) ->
                sheet.getResources().put(COSName.getPDFName("F"), font(FontName.HELVETICA));
    }

    // A dash lies over the line and a comma under it; a letter as high as two lines begins the first of them.
    @ParameterizedTest
    @CsvSource({
        "-can, 65 504 6 1 re f, 65, 88, 29.344, 12",
        "'can,', 97 497 2 4 re f, 75, 88, 24, 15",
        "Tcan, 60 480 12 32 re f, 60, 88, 34.344, 32"
    })
    void aDrawnSignOfAWordHasNoLineOfItsOwn(
            String given, String drawing, float left, float top, float width, float height) {
        PdfWord word = onlyWordOf(inHelvetica(
                "/Span << /ActualText (" + given + ") >> BDC BT /F 12 Tf 75 500 Td (can) Tj ET " + drawing + " EMC"));

        assertThat(word.text()).isEqualTo(given);
        assertPlace(word.place(), left, top, width, height);
        assertThat(word.font().size()).isEqualTo(12);
    }

    // A stroke at the edge of a line belongs to it: the lowest and the highest place of a letter.
    @ParameterizedTest
    @CsvSource({
        "56.7 497.5 6 1 re f, a_ b, 12.7 9.34",
        "56.7 496 6 1.1 re f, a_ b, 12.7 9.34",
        "56.7 508 3 3 re f, a^ b, 9.7 9.34",
        "56.7 511.9 3 3 re f, a^ b, 9.7 9.34"
    })
    void aStrokeBelongsToTheLineItTouches(String drawing, String given, String widths) {
        List<PdfWord> words = wordsOf(inHelvetica("/Span << /ActualText (" + given
                + ") >> BDC BT /F 12 Tf 50 500 Td (a) Tj 20 0 Td (b) Tj ET " + drawing + " EMC"));

        assertThat(words).extracting(PdfWord::text).containsExactly(given.split(" "));
        assertThat(words.getFirst().place().left()).isEqualTo(50);
        assertThat(words.getFirst().place().width()).isCloseTo(Float.parseFloat(widths.split(" ")[0]), within(CLOSE));
        assertThat(words.getLast().place().left()).isEqualTo(70);
    }

    // The letter n goes from 50 to 56, its middle is at 53, and its line from 497.5 to 510. A figure over the middle or
    // on another line is no letter, and the text is spread over the printed one.
    @ParameterizedTest
    @CsvSource({
        "n I, 53 500 8 8, n 50 6|I 53 8",
        "n I, 52.9 500 8 8, n 50 2|I 54 2",
        "n I, 51 500 8 8, n 50 2|I 54 2",
        "I n, 45 500 8 8, I 45 8|n 50 6",
        "I n, 45 500 7 8, I 45 7|n 50 6",
        "I n, 45 500 8.1 8, I 50 2|n 54 2",
        "n I, 54 500 1 8, n 50 6|I 54 1",
        "I n, 48 500 4 8, I 48 4|n 50 6",
        "n I, 60 509.9 2 2, n 50 6|I 60 2",
        "n I, 60 510 2 2, n 50 2|I 54 2",
        "n I, 60 496.5 2 1, n 50 6|I 60 2",
        "n I, 60 496.4 2 1, n 50 2|I 54 2",
        "I n, 40 496.5 2 1, I 40 2|n 50 6"
    })
    void aDrawnLetterStandsBesideThePrintedOneOnItsLine(String given, String rectangle, String told) {
        Drawing letter = (document, sheet, content) -> {
            sheet.getResources().put(COSName.getPDFName("C"), font(FontName.COURIER));
            orders("/Span << /ActualText (" + given + ") >> BDC BT /C 10 Tf 50 500 Td (n) Tj ET " + rectangle
                            + " re f EMC")
                    .on(document, sheet, content);
        };

        assertThat(wordsOf(letter))
                .extracting(word -> word.text() + " " + rounded(word.place().left()) + " "
                        + rounded(word.place().width()))
                .containsExactly(told.split("\\|"));
    }

    // The letter stands over a word of the next line, and a frame lies behind a word that goes up.
    @Test
    void onlyTheLettersOfItsOwnLineAreLookedAtBesideAFigure() {
        List<PdfWord> words = wordsOf(inHelvetica("/Span << /ActualText (I one two) >> BDC BT /F 12 Tf"
                + " 100 500 Td (one) Tj -50 -14 Td (two) Tj ET 60 500 2 9 re f EMC"));
        List<PdfWord> turned = wordsOf(inHelvetica("/Span << /ActualText (I can) >> BDC BT /F 12 Tf"
                + " 0 1 -1 0 200 300 Tm (can) Tj ET 180 270 30 60 re f 188 280 12 2 re f EMC"));

        assertThat(words).extracting(word -> word.place().left()).containsExactly(60f, 100f, 50f);
        assertPlace(turned.getFirst().place(), 188, 318, 12, 2);
    }

    // The space stands on a line of its own, and the drawing is as high as three of them.
    @Test
    void aPrintedSpaceTellsTheLineOfADrawnLetter() {
        assertThat(onlyPageOf(inHelvetica("/Span << /ActualText (I) >> BDC BT /F 12 Tf 80 500 Td ( ) Tj ET"
                                + " 40 440 60 60 re f EMC BT /F 12 Tf 110 460 Td (Below) Tj ET"))
                        .lines())
                .hasSize(2);
    }

    // The line goes up, down and back; the letter is drawn before the word and after it.
    @ParameterizedTest
    @CsvSource({
        "0 1 -1 0 200 300, 188 280 12 2, 188 340 12 2",
        "0 -1 1 0 200 300, 200 318 12 2, 200 260 12 2",
        "-1 0 0 -1 200 300, 218 288 2 12, 160 288 2 12"
    })
    void aLetterIsDrawnBesideATurnedWord(String matrix, String first, String last) {
        List<PdfWord> words = wordsOf(inHelvetica("/Span << /ActualText (I can l) >> BDC BT /F 12 Tf " + matrix
                + " Tm (can) Tj ET " + last + " re f " + first + " re f EMC"));

        assertThat(words).extracting(PdfWord::text).containsExactly("I", "can", "l");
        assertThat(List.of(words.getFirst(), words.getLast()))
                .extracting(word -> rounded(word.place().left()) + " "
                        + rounded(600 - word.place().top() - word.place().height()) + " "
                        + rounded(word.place().width()) + " "
                        + rounded(word.place().height()))
                .containsExactly(first, last);
    }

    // The place of a printed space tells the library the line, and the drawing beside other lines tells nothing.
    @ParameterizedTest
    @ValueSource(strings = {"BT /F 12 Tf 80 500 Td ( ) Tj ET", ""})
    void aHighPictureGivenAsALetterLeavesTheLinesBesideIt(String space) {
        assertThat(wordsOf(inHelvetica("/Span << /ActualText (I) >> BDC " + space
                        + " 40 300 320 260 re f EMC BT /F 12 Tf 50 460 Td (Below line) Tj ET")))
                .extracting(PdfWord::text)
                .containsExactlyInAnyOrder("I", "Below", "line");
    }

    // A sign whose letter the file does not tell stands for something: the drawing beside it is no letter then.
    @Test
    void aSignWithoutALetterOfItsOwnStandsForTheText() {
        PdfWord word = onlyWordOf((document, sheet, content) -> {
            content.beginMarkedContent(COSName.getPDFName("Span"), actualText("I"));
            write(content, fontWhereZMeans(document, "\u0000"), 12, Matrix.getTranslateInstance(75, 500), "Z");
            orders("50 500 2 12 re f").on(document, sheet, content);
            content.endMarkedContent();
        });

        assertThat(word.place().left()).isEqualTo(75);
    }

    // Each letter is compared with each figure and with a hundredth of the text. Here each of the two takes a hundred
    // thousand times for a part, and a page has a million.
    @Test
    void drawnLettersAreNotLookedForWithoutEnd() {
        String parts = "";
        for (int height = 500; height > 440; height -= 10) {
            parts += partWithDrawnLetters(9000, 1000, 100, height);
        }

        assertThat(wordsOf(inHelvetica(parts)))
                .filteredOn(word -> word.text().startsWith("I"))
                .extracting(word -> word.place().left())
                .containsExactly(50f, 50f, 50f, 50f, 50f, 75f);
    }

    @Test
    void manyDrawnFiguresBesideManyLettersAreReadInTime() {
        String parts = partWithDrawnLetters(1, 4_900, 300, 500).repeat(10);

        assertTimeout(Duration.ofSeconds(5), () -> reader.inspect(pdf(folder, inHelvetica(parts)), 30, () -> true));
    }

    private static String partWithDrawnLetters(int drawn, int letters, int figures, int height) {
        String text = "n".repeat(letters);
        return "/Span << /ActualText (" + "I".repeat(drawn) + " " + text + ") >> BDC BT /F 1 Tf 75 " + height + " Td ("
                + text + ") Tj ET " + ("50 " + height + " 2 1 re f ").repeat(figures) + "EMC ";
    }

    // The word stands on two lines, and a letter is drawn on each of them.
    @Test
    void aLetterIsDrawnOnItsOwnLine() {
        List<PdfWord> words = wordsOf(inHelvetica("/Span << /ActualText (one I two I) >> BDC BT /F 12 Tf"
                + " 100 500 Td (one) Tj -50 -14 Td (two) Tj ET 150 500 2 9 re f 150 486 2 9 re f EMC"));

        assertThat(words).extracting(PdfWord::text).containsExactly("one", "I", "two", "I");
        assertThat(words).extracting(word -> word.place().left()).containsExactly(100f, 150f, 50f, 150f);
        assertThat(words.get(1).place().top()).isLessThan(words.get(3).place().top());
    }

    // The spaces are painted between the letters, before them, after them; the last ones, in another line.
    @ParameterizedTest
    @ValueSource(
            strings = {
                "LETTERG SPACES LETTERO",
                "SPACES LETTERG LETTERO",
                "LETTERG LETTERO SPACES",
                "LETTERG LETTERO",
                "BT /N 18 Tf 200 300 Td (   ) Tj ET LETTERG LETTERO",
                "LETTERG BT /N 18 Tf 10 500 Td (   ) Tj ET LETTERO"
            })
    void spacesChangeNeitherThePlaceNorTheFontOfAWord(String signs) {
        // The same letters, and another text of the same length.
        for (String given : List.of("go", "GO")) {
            assertTheWordIsWhereItsLettersAre(signs, given);
        }
    }

    private void assertTheWordIsWhereItsLettersAre(String signs, String given) {
        String orders = signs.replace("SPACES", "BT /N 12 Tf 200 500 Td (   ) Tj ET")
                .replace("LETTERG", "BT /B 12 Tf 50 500 Td (g) Tj ET")
                .replace("LETTERO", "BT /B 12 Tf 57 500 Td (o) Tj ET");
        List<PdfWord> words = wordsOf((document, sheet, content) -> {
            sheet.getResources().put(COSName.getPDFName("N"), font(FontName.HELVETICA));
            sheet.getResources().put(COSName.getPDFName("B"), font(FontName.HELVETICA_BOLD));
            orders("/Span << /ActualText (" + given + ") >> BDC " + orders + " EMC BT /N 12 Tf 100 500 Td (on) Tj ET")
                    .on(document, sheet, content);
        });

        assertThat(words).extracting(PdfWord::text).containsExactly(given, "on");
        assertPlace(words.getFirst().place(), 50, 88, 14.332f, 12);
        assertThat(words.getFirst().font()).isEqualTo(new PdfFont(true, false, 12));
    }

    // Three units are the usual space at this size, however wide the drawn letter is.
    @ParameterizedTest
    @CsvSource({"63, 1", "64, 2", "65, 2"})
    void aDrawnLetterStandsApartFromTheNextWordByHalfASpace(int left, int words) {
        assertThat(wordsOf(inHelvetica("/Span << /ActualText (I) >> BDC 50 500 12 12 re f EMC BT /F 12 Tf " + left
                        + " 500 Td (big) Tj ET")))
                .hasSize(words);
    }

    @Test
    void aDrawnLetterOfACutPageIsCountedFromTheCornerThatIsSeen() {
        Path file = changedPdf(
                folder,
                document -> document.getPage(0).setCropBox(new PDRectangle(20, 100, 300, 450)),
                orders("/Span << /ActualText (I) >> BDC 50 500 2 12 re f EMC"));

        assertPlace(
                read(file)
                        .pages()
                        .getFirst()
                        .lines()
                        .getFirst()
                        .words()
                        .getFirst()
                        .place(),
                30,
                38,
                2,
                12);
    }

    // The library compares neighbours of the same size by their fonts.
    @ParameterizedTest
    @ValueSource(
            strings = {
                "LETTER BT /F 12 Tf 60 500 Td (am) Tj ET",
                "BT /F 12 Tf 60 500 Td (am) Tj ET LETTER",
                "LETTER BT /F 12 Tf 60 300 Td (am) Tj ET"
            })
    void aDrawnLetterStandsBesideATextOfTheSameSize(String orders) {
        Drawing drawing = inHelvetica(orders.replace("LETTER", "/Span << /ActualText (I) >> BDC 50 500 2 12 re f EMC"));

        assertThat(reader.inspect(pdf(folder, drawing), 30, () -> true).hasText())
                .isTrue();
        assertThat(wordsOf(drawing)).extracting(PdfWord::text).contains("I", "am");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/Span << /ActualText () >> BDC 50 500 2 12 re f EMC",
                "/Span << /ActualText ( ) >> BDC 50 500 2 12 re f EMC",
                "/Span << /Lang (en) >> BDC 50 500 2 12 re f EMC",
                "/Span << /ActualText (I) >> BDC 50 500 2 12 re n EMC",
                "/Span << /ActualText (I) >> BDC EMC 50 500 2 12 re f",
                "/Span << /ActualText (I) >> BDC 50 500 m S EMC",
                "/Span << /ActualText (I) >> BDC 50 500 2 re f EMC",
                "/Span << /ActualText (I) >> BDC /None Do EMC",
                "50 500 2 12 re f"
            })
    void aDrawingWithoutATextOrATextWithoutADrawingIsNoWord(String drawing) {
        assertThat(onlyPageOf(orders(drawing)).lines()).isEmpty();
    }

    private static Drawing withAPicture(String drawing) {
        return (document, sheet, content) -> {
            sheet.getResources().put(COSName.getPDFName("Im"), TestPdfs.picture(document));
            orders(drawing).on(document, sheet, content);
        };
    }

    private static Drawing inHelvetica(String drawing) {
        return (document, sheet, content) -> {
            sheet.getResources().put(COSName.getPDFName("F"), font(FontName.HELVETICA));
            orders(drawing).on(document, sheet, content);
        };
    }

    private List<PdfWord> wordsOf(Drawing drawing) {
        return onlyPageOf(drawing).lines().stream()
                .flatMap(line -> line.words().stream())
                .toList();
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
    void aNameOfAFontAsLongAsAFileIsLookedAtOnceThoughItsPartIsDrawnManyTimes() {
        Path file = changedPdf(
                folder,
                document -> {
                    PDFormXObject form = new PDFormXObject(document);
                    form.setBBox(new PDRectangle(0, 0, 400, 600));
                    form.setResources(new PDResources());
                    PDType1Font font = font(FontName.HELVETICA);
                    font.getCOSObject().setName(COSName.BASE_FONT, "aB".repeat(20_000));
                    form.getResources().put(COSName.getPDFName("F"), font);
                    try (OutputStream bytes = form.getStream().createOutputStream()) {
                        bytes.write("BT /F 12 Tf 50 500 Td (n) Tj ET".getBytes(StandardCharsets.US_ASCII));
                    }
                    document.getPage(0).getResources().put(COSName.getPDFName("Form"), form);
                },
                orders("/Form Do ".repeat(10_000)));

        assertThat(reader.inspect(file, 30, () -> true).hasText()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"mt", "bold", "Bold", "italic", "-", "B"})
    void aNameThatRepeatsItselfDoesNotStopTheReading(String part) {
        assertThat(onlyWordOf(textInAFont("bold" + part.repeat(50_000) + "q", descriptor -> {}))
                        .text())
                .isEqualTo("word");
    }

    @Test
    @Timeout(30)
    void aNameOfAFontAsLongAsAFileIsLookedAtOnceAndNotForEveryLetter() {
        Path file = pdf(folder, (document, sheet, content) -> {
            PDType1Font font = font(FontName.HELVETICA);
            font.getCOSObject().setName(COSName.BASE_FONT, "aB".repeat(20_000));
            write(content, font, 12, Matrix.getTranslateInstance(50, 500), "n".repeat(100_000));
        });

        assertThat(reader.inspect(file, 30, () -> true).hasText()).isTrue();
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

        assertThat(reader.inspect(most, 30, () -> true).hasText()).isTrue();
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

        assertThat(reader.inspect(most, 30, () -> true).hasText()).isTrue();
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

    // The share of a character is no exact number: the end of the last one once went over the last sign.
    @Test
    void aTextOfAnyLengthIsSpreadOverAnyNumberOfSigns() {
        String text = "Write a line about Paris and send it to a friend of yours today.";
        // One page for each number of signs, one line for each length: a file for each of them would take seconds.
        Drawing[] pages = new Drawing[20];
        for (int page = 0; page < pages.length; page++) {
            int signs = page + 1;
            pages[page] = (document, sheet, content) -> {
                for (int length = signs; length <= text.length(); length++) {
                    content.beginMarkedContent(COSName.getPDFName("Span"), actualText(text.substring(0, length)));
                    write(
                            content,
                            font(FontName.HELVETICA),
                            6,
                            Matrix.getTranslateInstance(50, 590 - 9 * length),
                            "n".repeat(signs));
                    content.endMarkedContent();
                }
            };
        }

        List<PdfPage> read = read(pdf(folder, pages)).pages();

        for (int signs = 1; signs <= pages.length; signs++) {
            List<PdfLine> lines = read.get(signs - 1).lines();
            assertThat(lines).hasSize(text.length() - signs + 1);
            for (int number = 0; number < lines.size(); number++) {
                String given = text.substring(0, signs + number);
                PdfRect last = lines.get(number).words().getLast().place();
                assertThat(lines.get(number).text()).isEqualTo(given.strip());
                if (!given.endsWith(" ")) {
                    assertThat(last.left() + last.width()).isCloseTo(50 + signs * 0.556f * 6, within(CLOSE));
                }
            }
        }
    }

    // A letter with an accent, one that takes two places in a text and a smile of several signs count as one.
    @ParameterizedTest
    @ValueSource(strings = {"\u00E1", "a\u0301", "\uD835\uDC00", "\uD83D\uDC69\u200D\uD83D\uDCBB"})
    void howACharacterIsWrittenDoesNotMoveTheNextWord(String first) {
        List<PdfWord> words = onlyPageOf(actualTextOver(first + " B", "n n"))
                .lines()
                .getFirst()
                .words();

        assertThat(words).extracting(PdfWord::text).containsExactly(first, "B");
        assertPlace(words.get(1).place(), 60.008f, 88, 6.672f, 12);
    }

    @ParameterizedTest
    @CsvSource({"Z, A", "Zno, A no"})
    void aSignWithoutATextDoesNotReachBackToTheWordBeforeIt(String second, String text) {
        PdfLine line = onlyPageOf((document, sheet, content) -> {
                    PDType1Font zero = TestPdfs.fontWhereZMeans(document, "\u0000");
                    write(content, zero, 12, Matrix.getTranslateInstance(50, 500), "A");
                    write(content, zero, 12, Matrix.getTranslateInstance(200, 500), second);
                })
                .lines()
                .getFirst();

        assertThat(line.text()).isEqualTo(text);
        assertPlace(line.words().getFirst().place(), 50, 88, 8.004f, 12);
        // The place of the sign itself stays: something may be painted there.
        assertThat(line.words().getLast().place().left()).isCloseTo(second.equals("Z") ? 50 : 200, within(CLOSE));
    }

    // The text goes over a gap at the end of a line, then over two lines, then up and down as an index does.
    @ParameterizedTest
    @CsvSource({"94, 500, 94, 88", "50, 480, 50, 108", "70.016, 504, 70.016, 84"})
    void aWordGivenInsteadOfSignsStandsWhereItsSignsArePainted(float x, float y, float left, float top) {
        List<PdfWord> words = onlyPageOf((document, sheet, content) -> {
                    content.beginMarkedContent(COSName.getPDFName("Span"), actualText("abc def"));
                    // Seven signs for seven characters: the space has a sign of its own.
                    write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(50, 500), "nnn ");
                    write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(x, y), "nnn");
                    content.endMarkedContent();
                })
                .lines()
                .getFirst()
                .words();

        assertThat(words).extracting(PdfWord::text).containsExactly("abc", "def");
        assertPlace(words.get(0).place(), 50, 88, 20.016f, 12);
        assertPlace(words.get(1).place(), left, top, 20.016f, 12);
    }

    @Test
    void aWordGivenInsteadOfSignsOfTwoLinesIsToldWhereItBegins() {
        PdfWord word = onlyWordOf((document, sheet, content) -> {
            content.beginMarkedContent(COSName.getPDFName("Span"), actualText("example"));
            write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(350, 500), "exam");
            write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(50, 480), "ple");
            content.endMarkedContent();
        });

        assertThat(word.text()).isEqualTo("example");
        assertThat(word.place().left()).isCloseTo(350, within(CLOSE));
        assertThat(word.place().top()).isCloseTo(88, within(CLOSE));
        assertThat(word.place().height()).isCloseTo(12, within(CLOSE));
    }

    // By half the size of the letters the second part is on another line, unless it goes on as an index does.
    @ParameterizedTest
    @CsvSource({
        "1, 0, 51.5, 494, 50, 88, 26.688, 12",
        "1, 0, 51.5, 506, 50, 88, 26.688, 12",
        "1, 0, 51.75, 494, 50, 88, 26.688, 18",
        "1, 0, 51.5, 494.5, 50, 88, 26.688, 17.5",
        "1, 0, 80, 506, 50, 82, 50.016, 18",
        // From three quarters of the size on it is no index: the next line may begin farther to the right.
        "1, 0, 80, 508.75, 50, 79.25, 50.016, 20.75",
        "1, 0, 80, 509, 50, 88, 26.688, 12",
        "1, 0, 80, 491, 50, 88, 26.688, 12",
        "1, 0, 60, 480, 50, 88, 26.688, 12",
        "1, 0, 60, 400, 50, 88, 26.688, 12",
        "1, 0, 60, 520, 50, 88, 26.688, 12",
        "1, 0, 80, 494.5, 50, 88, 50.016, 17.5",
        "1, 0, 80, 505.5, 50, 82.5, 50.016, 17.5",
        "0, 1, 56, 501.5, 38, 73.312, 12, 26.688",
        "0, 1, 56, 530, 38, 49.984, 18, 50.016",
        "0.70710678, 0.70710678, 78.284271, 528.284271, 41.515, 49.078, 50.923, 50.923",
        "0.70710678, 0.70710678, 34, 484, 25.515, 72.643, 43.357, 43.357",
        "0, 1, 55.5, 530, 38, 49.984, 17.5, 50.016"
    })
    void howFarASignMayStandFromTheLineOfItsWord(
            float cosine, float sine, float x, float y, float left, float top, float width, float height) {
        PdfWord word = onlyWordOf((document, sheet, content) -> {
            content.beginMarkedContent(COSName.getPDFName("Span"), actualText("example"));
            write(content, font(FontName.HELVETICA), 12, new Matrix(cosine, sine, -sine, cosine, 50, 500), "nnnn");
            write(content, font(FontName.HELVETICA), 12, new Matrix(cosine, sine, -sine, cosine, x, y), "nnn");
            content.endMarkedContent();
        });

        assertPlace(word.place(), left, top, width, height);
    }

    @Test
    void theTextOfOneSignOfAFontIsMeasuredToo() {
        Path most = pdf(folder, signsOfTwoHundredLetters(500));
        Path tooMany = pdf(folder, signsOfTwoHundredLetters(501));

        assertThat(reader.inspect(most, 30, () -> true).hasText()).isTrue();
        assertRefused(tooMany, UnreadablePdfException.class);
    }

    private static Drawing signsOfTwoHundredLetters(int count) {
        return (document, sheet, content) -> write(
                content,
                TestPdfs.fontWhereZMeans(document, "a".repeat(200)),
                12,
                Matrix.getTranslateInstance(50, 500),
                "Z".repeat(count));
    }

    @Test
    void signsHiddenByAnEmptyTextBelongToNoWord() {
        PdfWord word = onlyWordOf((document, sheet, content) -> {
            write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(50, 500), "A");
            content.beginMarkedContent(COSName.getPDFName("Span"), actualText(""));
            write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(200, 500), "hidden");
            content.endMarkedContent();
        });

        assertThat(word.text()).isEqualTo("A");
        assertPlace(word.place(), 50, 88, 8.004f, 12);
    }

    @Test
    void twoTextsGivenInsteadOfSignsKeepTheirOwnSigns() {
        List<PdfWord> words = onlyPageOf((document, sheet, content) -> {
                    float left = 50;
                    for (String text : List.of("one", "two")) {
                        content.beginMarkedContent(COSName.getPDFName("Span"), actualText(text));
                        write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(left, 500), "nnn");
                        content.endMarkedContent();
                        left += 100;
                    }
                    // More ends than beginnings, and a part without such a text.
                    orders("EMC EMC /Em BMC").on(document, sheet, content);
                    write(content, font(FontName.HELVETICA), 12, Matrix.getTranslateInstance(250, 500), "after");
                })
                .lines()
                .getFirst()
                .words();

        assertThat(words).extracting(PdfWord::text).containsExactly("one", "two", "after");
        assertPlace(words.get(0).place(), 50, 88, 20.016f, 12);
        assertPlace(words.get(1).place(), 150, 88, 20.016f, 12);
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
