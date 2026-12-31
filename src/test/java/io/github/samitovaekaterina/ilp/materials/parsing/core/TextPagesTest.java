package io.github.samitovaekaterina.ilp.materials.parsing.core;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.materials.pdf.PdfDocument;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfFont;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfPage;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfRect;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfWord;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class TextPagesTest {

    @Test
    void aSmallerLastLineThatAnotherPageEndsWithIsARunningLine() {
        PdfPage first = page(
                1, line(680, 10, "One"), line(694, 10, "Two"), line(755, 8, "2.4.11 https://example.org/page/308476"));
        PdfPage second = page(
                2, line(100, 10, "Three"), line(114, 10, "Four"), line(755, 8, "17.3 https://example.org/page/12"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second)));

        assertThat(textOf(pages.get(0))).containsExactly("One", "Two");
        assertThat(textOf(pages.get(1))).containsExactly("Three", "Four");
    }

    @Test
    void aSmallerFirstLineThatAnotherPageStartsWithIsARunningLine() {
        PdfPage first = page(1, line(35, 10, "Unit 1 The Author"), line(50, 12, "One"), line(64, 12, "Two"));
        PdfPage second = page(2, line(35, 10, "Unit 2 The Author"), line(50, 12, "Three"), line(64, 12, "Four"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second)));

        assertThat(textOf(pages.get(0))).containsExactly("One", "Two");
        assertThat(textOf(pages.get(1))).containsExactly("Three", "Four");
    }

    @Test
    void bothEndsOfAPageCanHoldARunningLine() {
        PdfPage first =
                page(1, line(35, 10, "Unit 2"), line(72, 12, "One"), line(86, 12, "Two"), line(728, 11, "Page | 76"));
        PdfPage second = page(
                2, line(35, 10, "Unit 2"), line(72, 12, "Three"), line(86, 12, "Four"), line(728, 11, "Page | 77"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second)));

        assertThat(textOf(pages.get(0))).containsExactly("One", "Two");
        assertThat(textOf(pages.get(1))).containsExactly("Three", "Four");
    }

    @Test
    void aSmallerLineFarFromTheTextStaysWhenNoOtherPageHasIt() {
        PdfPage alone =
                page(1, line(35, 8, "Name: ____"), line(100, 10, "One"), line(114, 10, "Two"), line(700, 8, "7"));
        PdfPage withANote =
                page(2, line(100, 10, "One"), line(114, 10, "Two"), line(700, 8, "1 delayed = later than planned"));
        PdfPage withABank =
                page(3, line(100, 10, "Three"), line(114, 10, "Four"), line(700, 8, "Word bank: a bag, a case"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(withANote, withABank)));

        assertThat(textOf(alone)).containsExactly("Name: ____", "One", "Two", "7");
        assertThat(textOf(pages.get(0))).containsExactly("One", "Two", "1 delayed = later than planned");
        assertThat(textOf(pages.get(1))).containsExactly("Three", "Four", "Word bank: a bag, a case");
    }

    @Test
    void aLineInTheSizeOfTheTextStaysThoughAnotherPageHasItToo() {
        PdfPage first = page(1, line(53, 10, "Part 1"), line(120, 10, "a. different"), line(134, 10, "5. b"));
        PdfPage second = page(2, line(53, 10, "Part 2"), line(120, 10, "b. same"), line(134, 10, "16. b"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second)));

        assertThat(textOf(pages.get(0))).containsExactly("Part 1", "a. different", "5. b");
        assertThat(textOf(pages.get(1))).containsExactly("Part 2", "b. same", "16. b");
    }

    @Test
    void aLineInTheSizeOfTheTextIsARunningLineWhenAnotherPageHasItSetSmallerThanItsText() {
        PdfPage ofTheUsualSize = page(1, line(680, 12, "One"), line(707, 12, "Two"), line(728, 11, "Page | 20"));
        PdfPage ofASmallerSize = page(2, line(680, 11, "Three"), line(707, 11, "Four"), line(728, 11, "Page | 21"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(ofTheUsualSize, ofASmallerSize)));

        assertThat(textOf(pages.get(0))).containsExactly("One", "Two");
        assertThat(textOf(pages.get(1))).containsExactly("Three", "Four");
    }

    @Test
    void aNumberInTheSizeOfTheTextIsARunningLineWhenItGrowsWithThePages() {
        PdfPage first =
                page(1, line(40, 12, "11"), line(660, 12, "25. One"), line(674, 12, "26. Two"), line(690, 12, "1"));
        PdfPage second =
                page(2, line(40, 12, "12"), line(660, 12, "27. Three"), line(674, 12, "28. Four"), line(690, 12, "2"));
        PdfPage third = page(3, line(690, 12, "3"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second, third)));

        assertThat(textOf(pages.get(0))).containsExactly("25. One", "26. Two");
        assertThat(textOf(pages.get(1))).containsExactly("27. Three", "28. Four");
        assertThat(pages.get(2).lines()).isEmpty();
    }

    @Test
    void aNumberOfAPageMayHaveNineDigitsAndDigitsThatTakeTwoCharsEach() {
        PdfPage first = page(1, line(40, 12, "\uD835\uDFD4"), line(660, 12, "One"), line(690, 12, "123456789"));
        PdfPage second = page(2, line(40, 12, "\uD835\uDFD5"), line(660, 12, "Two"), line(690, 12, "123456790"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second)));

        assertThat(textOf(pages.get(0))).containsExactly("One");
        assertThat(textOf(pages.get(1))).containsExactly("Two");
    }

    @Test
    void aNumberGrowsWithThePagesAlsoOverAPageWithoutIt() {
        PdfPage first = page(21, line(660, 12, "One"), line(674, 12, "Two"), line(690, 12, "\u0665"));
        PdfPage second = page(22, line(660, 12, "Three"), line(674, 12, "Four"));
        PdfPage third = page(23, line(660, 12, "Five"), line(674, 12, "Six"), line(690, 12, "\u0667"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second, third)));

        assertThat(textOf(pages.get(0))).containsExactly("One", "Two");
        assertThat(textOf(pages.get(1))).containsExactly("Three", "Four");
        assertThat(textOf(pages.get(2))).containsExactly("Five", "Six");
    }

    @Test
    void aNumberInTheSizeOfTheTextStaysWhenItDoesNotGrowWithThePages() {
        PdfPage first = page(1, line(53, 10, "17"), line(90, 10, "One"), line(700, 10, "3"));
        PdfPage second = page(2, line(53, 10, "4"), line(90, 10, "Two"), line(700, 10, "3"));
        PdfPage third = page(3, line(53, 10, "30"), line(90, 10, "Three"), line(700, 10, "1234567890"));
        PdfPage fourth = page(4, line(53, 10, "9"), line(90, 10, "Four"), line(700, 10, "1234567891"));
        PdfPage fifth = page(5, line(53, 10, "Five"), line(700, 10, "0"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second, third, fourth, fifth)));

        assertThat(textOf(pages.get(4))).containsExactly("Five", "0");
        assertThat(textOf(pages.get(0))).containsExactly("17", "One", "3");
        assertThat(textOf(pages.get(1))).containsExactly("4", "Two", "3");
        assertThat(textOf(pages.get(2))).containsExactly("30", "Three", "1234567890");
        assertThat(textOf(pages.get(3))).containsExactly("9", "Four", "1234567891");
    }

    @Test
    void aNumberWithADotOrWithWordsStaysThoughItGrowsWithThePages() {
        PdfPage first = page(1, line(53, 10, "2."), line(90, 10, "One"), line(700, 10, "Part 1"));
        PdfPage second = page(2, line(53, 10, "3."), line(90, 10, "Two"), line(700, 10, "Part 2"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second)));

        assertThat(textOf(pages.get(0))).containsExactly("2.", "One", "Part 1");
        assertThat(textOf(pages.get(1))).containsExactly("3.", "Two", "Part 2");
    }

    @Test
    void aNumberAtAnotherHeightDoesNotMakeANumberRunning() {
        PdfPage first = page(1, line(90, 10, "One"), line(104, 10, "Two"), line(700, 10, "1"));
        PdfPage second = page(2, line(90, 10, "Three"), line(104, 10, "Four"), line(702, 10, "2"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second)));

        assertThat(textOf(pages.get(0))).containsExactly("One", "Two", "1");
        assertThat(textOf(pages.get(1))).containsExactly("Three", "Four", "2");
    }

    @Test
    void aLineAtAnotherHeightOrWithOtherWordsIsNotTheSameLine() {
        PdfPage page = page(1, line(680, 12, "One"), line(707, 12, "Two"), line(728, 11, "Page | 36"));
        PdfPage aPointLower = page(2, line(680, 12, "One"), line(707, 12, "Two"), line(729, 11, "Page | 37"));
        PdfPage withOtherWords = page(3, line(680, 12, "One"), line(707, 12, "Two"), line(727.5f, 11, "Sheet | 38"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(page, aPointLower, withOtherWords)));

        assertThat(textOf(pages.get(0))).containsExactly("One", "Two", "Page | 36");
        assertThat(textOf(pages.get(1))).containsExactly("One", "Two", "Page | 37");
        assertThat(textOf(pages.get(2))).containsExactly("One", "Two", "Sheet | 38");
    }

    @Test
    void aLineLessThanAPointHigherOrLowerIsTheSameLine() {
        PdfPage page = page(1, line(680, 12, "One"), line(707, 12, "Two"), line(728.49f, 11, "Page | 36"));
        PdfPage lower = page(2, line(680, 12, "Three"), line(707, 12, "Four"), line(729.4f, 11, "Page | 37"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(page, lower)));

        assertThat(textOf(pages.get(0))).containsExactly("One", "Two");
        assertThat(textOf(pages.get(1))).containsExactly("Three", "Four");
    }

    @Test
    void theNumbersOfARunningLineMayBeWrittenInTheDigitsOfAnyScript() {
        PdfPage first =
                page(1, line(680, 12, "One"), line(707, 12, "Two"), line(728, 11, "\u0635\u0641\u062d\u0629 \u0663"));
        PdfPage second = page(
                2,
                line(680, 12, "Three"),
                line(707, 12, "Four"),
                line(728, 11, "\u0635\u0641\u062d\u0629 \u0661\u0662.\u0663"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second)));

        assertThat(textOf(pages.get(0))).containsExactly("One", "Two");
        assertThat(textOf(pages.get(1))).containsExactly("Three", "Four");
    }

    @Test
    void aDotBelongsToANumberOnlyBetweenTwoDigits() {
        PdfPage first =
                page(1, line(35, 8, "Part 1."), line(50, 10, "One"), line(64, 10, "Two"), line(700, 8, "Part .5"));
        PdfPage second =
                page(2, line(35, 8, "Part 2"), line(50, 10, "Three"), line(64, 10, "Four"), line(700, 8, "Part 6"));
        PdfPage third = page(3, line(35, 8, "Part 1.x"), line(50, 10, "Five"), line(64, 10, "Six"));
        PdfPage fourth = page(4, line(35, 8, "Part 2x"), line(50, 10, "Seven"), line(64, 10, "Eight"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second, third, fourth)));

        assertThat(textOf(pages.get(0))).containsExactly("Part 1.", "One", "Two", "Part .5");
        assertThat(textOf(pages.get(1))).containsExactly("Part 2", "Three", "Four", "Part 6");
        assertThat(textOf(pages.get(2))).containsExactly("Part 1.x", "Five", "Six");
        assertThat(textOf(pages.get(3))).containsExactly("Part 2x", "Seven", "Eight");
    }

    @Test
    void aNumberOfAHundredThousandPartsIsReadLikeAnyOther() {
        PdfPage first = page(1, line(35, 8, "Unit 1" + ".1".repeat(100_000)), line(50, 10, "One"), line(64, 10, "Two"));
        PdfPage second =
                page(2, line(35, 8, "Unit 2" + ".2".repeat(100_000)), line(50, 10, "Three"), line(64, 10, "Four"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second)));

        assertThat(textOf(pages.get(0))).containsExactly("One", "Two");
        assertThat(textOf(pages.get(1))).containsExactly("Three", "Four");
    }

    @Test
    void theWordsOfARunningLineAreTheSameSignForSign() {
        List<List<String>> lastLines = List.of(List.of("Page", "PAGE"), List.of("Page 3", "Page"), List.of("Aa", "BB"));

        for (List<String> pair : lastLines) {
            PdfPage first = page(1, line(100, 10, "One"), line(114, 10, "Two"), line(700, 8, pair.get(0)));
            PdfPage second = page(2, line(100, 10, "Three"), line(114, 10, "Four"), line(700, 8, pair.get(1)));

            List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second)));

            assertThat(textOf(pages.get(0))).containsExactly("One", "Two", pair.get(0));
            assertThat(textOf(pages.get(1))).containsExactly("Three", "Four", pair.get(1));
        }
    }

    @Test
    void theOtherEndOfTheSamePageDoesNotMakeALineRunning() {
        PdfPage page = page(1, line(700, 8, "3"), line(100, 10, "One"), line(114, 10, "Two"), line(700.5f, 8, "4"));

        assertThat(textOf(page)).containsExactly("3", "One", "Two", "4");
    }

    @Test
    void aLineInsideAnotherPageDoesNotMakeALineRunning() {
        PdfPage page = page(1, line(680, 12, "One"), line(707, 12, "Two"), line(728, 11, "See page 5"));
        PdfPage other = page(
                2, line(700, 12, "One"), line(714, 12, "Two"), line(728, 11, "See page 6"), line(742, 12, "Three"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(page, other)));

        assertThat(textOf(pages.get(0))).containsExactly("One", "Two", "See page 5");
        assertThat(textOf(pages.get(1))).containsExactly("One", "Two", "See page 6", "Three");
    }

    @Test
    void aPageWithNothingButARunningLineIsLeftWithoutText() {
        PdfPage empty = page(1, line(728, 11, "Page | 1"));
        PdfPage page = page(2, line(680, 12, "One"), line(707, 12, "Two"), line(728, 11, "Page | 2"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(empty, page)));

        assertThat(pages.get(0).lines()).isEmpty();
        assertThat(textOf(pages.get(1))).containsExactly("One", "Two");
    }

    @Test
    void onlyTheVeryLastAndTheVeryFirstLineOfAPageCanBeRunningLines() {
        PdfPage first = pageWithTwoRunningLinesAtEachEnd(1, "7");
        PdfPage second = pageWithTwoRunningLinesAtEachEnd(2, "8");

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second)));

        assertThat(pages)
                .allSatisfy(page -> assertThat(textOf(page))
                        .containsExactly(
                                "Chapter 1", "One", "Two", "Three", "Four", "Five", "Copyright of the author"));
    }

    @Test
    void theSizeOfALineIsTheSizeOfItsLargestWord() {
        PdfLine withAMark = new PdfLine(List.of(
                new PdfWord("2", new PdfRect(50, 702, 4, 7.2f), new PdfFont(false, false, 7.2f)),
                new PdfWord("A lot of them", new PdfRect(56, 700, 90, 10), new PdfFont(false, false, 10))));
        PdfPage first = page(1, line(100, 10, "One"), line(115, 10, "Two"), withAMark);
        PdfPage second = page(2, line(100, 10, "Three"), line(115, 10, "Four"), withAMark);

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second)));

        assertThat(textOf(pages.get(0))).containsExactly("One", "Two", "2 A lot of them");
        assertThat(textOf(pages.get(1))).containsExactly("Three", "Four", "2 A lot of them");
    }

    @Test
    void theMainTextOfAPageIsSetInTheSizeOfMostOfItsLines() {
        PdfPage page = page(
                1,
                line(100, 9.6f, "1. a"),
                line(118, 9.6f, "2. b"),
                line(136, 9.6f, "3. c"),
                line(160, 8.6f, "This page is shared under a licence and was authored, remixed or curated"),
                line(172, 8.6f, "by an author via source content that was edited to the style of a platform"));

        assertThat(TextPages.of(new PdfDocument(List.of(page))).getFirst().mainSize())
                .isEqualTo(9.6f);
    }

    @Test
    void ofTwoSizesWithAsManyLinesTheLargerIsTheSizeOfTheMainText() {
        PdfPage smallerFirst = page(1, line(60, 8, "A licence"), line(100, 13.5f, "A title"));
        PdfPage largerFirst = page(2, line(60, 13.5f, "A title"), line(100, 8, "A licence"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(smallerFirst, largerFirst)));

        assertThat(pages).extracting(TextPage::mainSize).containsExactly(13.5f, 13.5f);
    }

    @Test
    void ofSizesWithAsManyLinesTheMainSizeOfThePageBeforeIsTheMainOne() {
        PdfPage text = page(1, line(60, 13.5f, "A title"), line(100, 9.6f, "One"), line(114, 9.6f, "Two"));
        PdfPage withoutLines = page(2);
        PdfPage index = page(3, line(60, 13.5f, "Index"), line(100, 11.3f, "D"), line(120, 9.6f, "dire"));
        PdfPage ofOtherSizes = page(4, line(60, 20, "The end"), line(100, 14, "A note"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(text, withoutLines, index, ofOtherSizes)));

        assertThat(pages).extracting(TextPage::mainSize).containsExactly(9.6f, 0f, 9.6f, 20f);
    }

    @Test
    void anEndThatAnotherPageHasTooHasNoSayInTheMainSizeWhenOtherLinesAreThere() {
        PdfPage first = page(1, line(35, 9, "Unit 1"), line(100, 12, "One"), line(728, 9, "Page 1 of 3"));
        PdfPage second = page(
                2, line(35, 9, "Unit 1"), line(100, 12, "Two"), line(114, 12, "Three"), line(728, 9, "Page 2 of 3"));
        PdfPage withoutText = page(3, line(35, 9, "Unit 1"), line(728, 9, "Page 3 of 3"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second, withoutText)));

        assertThat(pages).extracting(TextPage::mainSize).containsExactly(12f, 12f, 9f);
        assertThat(textOf(pages.get(0))).containsExactly("One");
        assertThat(textOf(pages.get(1))).containsExactly("Two", "Three");
        assertThat(pages.get(2).lines()).isEmpty();
    }

    @Test
    void theMainSizeOfAPageCountsWithoutItsOwnRepeatedEndsAndNotThoseOfAnotherPage() {
        PdfPage first = page(1, line(35, 8, "Header"), line(100, 8, "a note"), line(114, 10, "One"));
        PdfPage second = page(2, line(100, 10, "Two"), line(114, 10, "Three"));
        PdfPage third = page(3, line(35, 8, "Header"), line(100, 8, "a note"), line(114, 10, "Four"));
        PdfPage fourth = page(4, line(100, 10, "Five"), line(114, 10, "Six"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second, third, fourth)));

        assertThat(pages.get(0).mainSize()).isEqualTo(10f);
        assertThat(textOf(pages.get(0))).containsExactly("a note", "One");
        assertThat(textOf(pages.get(2))).containsExactly("a note", "Four");
    }

    @Test
    void aPageWithATitleAndARunningLineKeepsOnlyTheTitle() {
        PdfPage first = page(1, line(60, 13.5f, "A title"), line(755, 8, "2.1.1 https://example.org/1"));
        PdfPage second = page(2, line(60, 13.5f, "Another title"), line(755, 8, "2.2.1 https://example.org/2"));

        List<TextPage> pages = TextPages.of(new PdfDocument(List.of(first, second)));

        assertThat(textOf(pages.get(0))).containsExactly("A title");
        assertThat(textOf(pages.get(1))).containsExactly("Another title");
    }

    @Test
    void aPageWithOneLineKeepsIt() {
        TextPage page = TextPages.of(new PdfDocument(List.of(page(1, line(700, 8, "1")))))
                .getFirst();

        assertThat(textOf(page)).containsExactly("1");
        assertThat(page.mainSize()).isEqualTo(8f);
    }

    @Test
    void aPageWithoutLinesStaysWithoutText() {
        TextPage page = TextPages.of(new PdfDocument(List.of(page(1)))).getFirst();

        assertThat(page.lines()).isEmpty();
        assertThat(page.mainSize()).isZero();
    }

    @Test
    void aLineWithoutWordsIsNotText() {
        PdfPage page = page(1, new PdfLine(List.of()), line(100, 10, "One"), new PdfLine(List.of()));

        assertThat(textOf(page)).containsExactly("One");
    }

    @Test
    void thePagesKeepTheirNumbersAndTheirOrder() {
        PdfDocument document = new PdfDocument(List.of(page(3, line(100, 10, "One")), page(7), page(9)));

        assertThat(TextPages.of(document)).extracting(TextPage::number).containsExactly(3, 7, 9);
    }

    @Test
    void theLinesOfAPageCannotBeChangedFromOutside() {
        List<PdfLine> lines = new ArrayList<>(List.of(line(100, 10, "One")));
        TextPage page = new TextPage(1, 10, lines);

        lines.clear();

        assertThat(textOf(page)).containsExactly("One");
    }

    private static List<String> textOf(PdfPage page) {
        return textOf(TextPages.of(new PdfDocument(List.of(page))).getFirst());
    }

    private static List<String> textOf(TextPage page) {
        return page.lines().stream().map(PdfLine::text).toList();
    }

    private static PdfPage pageWithTwoRunningLinesAtEachEnd(int number, String numberOfThePage) {
        return page(
                number,
                line(20, 8, "The Book"),
                line(32, 8, "Chapter 1"),
                line(100, 10, "One"),
                line(115, 10, "Two"),
                line(130, 10, "Three"),
                line(145, 10, "Four"),
                line(160, 10, "Five"),
                line(688, 8, "Copyright of the author"),
                line(700, 8, numberOfThePage));
    }

    private static PdfPage page(int number, PdfLine... lines) {
        return new PdfPage(number, 612, 792, Arrays.asList(lines), List.of(), List.of(), List.of());
    }

    private static PdfLine line(float top, float size, String text) {
        return new PdfLine(
                List.of(new PdfWord(text, new PdfRect(72, top, 200, size), new PdfFont(false, false, size))));
    }
}
