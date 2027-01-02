package io.github.samitovaekaterina.ilp.materials.parsing.core;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.materials.pdf.PdfRect;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ExerciseReaderTest extends DocumentOfLines {

    // The gap that divides the cells of a row has to be wider than 15 points here.
    private static final float GAP = 16;

    @BeforeEach
    void theDocumentStartsWithAFullLineAndAnExercise() {
        text(FULL_LINE);
        bold("Exercise 1-The Story");
    }

    // The items

    @Test
    void anItemHasItsNumberItsTextItsPageAndItsPlaceOnThePage() {
        text("Read the story.");
        text("1. Who is Anna?");
        text("2) Who is Maria?");
        bold("Exercise 2-The Words");
        text("1. Who is Dan?");
        newPage();
        text("2. Who is Eve?");

        assertThat(exercises().get(0).body().items())
                .containsExactly(
                        new ExerciseItem(1, "Who is Anna?", List.of(), 1, 1, 1),
                        new ExerciseItem(2, "Who is Maria?", List.of(), 1, 2, 1));
        assertThat(exercises().get(1).body().items())
                .containsExactly(
                        new ExerciseItem(1, "Who is Dan?", List.of(), 1, 3, 1),
                        new ExerciseItem(2, "Who is Eve?", List.of(), 2, 1, 1));
    }

    @Test
    void theTextOfAnItemGoesOnToTheNextNumberOverLinesAndPages() {
        text("1. Who is Anna and where does she live with her well-");
        add(EDGE + 20, plain("known friend?"));
        down(40);
        text("Write your answer here:");
        newPage();
        text("________");
        text("2. Who is Maria?");

        assertThat(items())
                .containsExactly(
                        "1. Who is Anna and where does she live with her well-known friend?"
                                + " Write your answer here: ________",
                        "2. Who is Maria?");
    }

    @ParameterizedTest
    @CsvSource({
        "1.Anna ___ here, 1, Anna ___ here",
        "12. Anna, 0, ''",
        "1. 1. Anna, 1, 1. Anna",
        "01. Anna, 1, Anna",
        "1.) Anna, 1, Anna",
        "1..) Anna, 1, .) Anna",
        "1)) Anna, 1, ) Anna"
    })
    void onlyTheFirstNumberIsNotAPartOfTheText(String line, int number, String text) {
        text(line);

        assertThat(items()).containsExactlyElementsOf(number == 0 ? List.of() : List.of(number + ". " + text));
    }

    @Test
    void severalItemsInOneLineAreCutBeforeTheirNumbers() {
        text("1. a 2.nd book 2. a pen 3. a cup");
        text("4. a hat");
        add(EDGE, plain("5. a dog"), plain("6. a cat").after(GAP));

        assertThat(items())
                .containsExactly("1. a 2.nd book", "2. a pen", "3. a cup", "4. a hat", "5. a dog", "6. a cat");
    }

    @Test
    void aNumberThatTheNextLineStartsWithIsAWordOfTheText() {
        text("1. Anna is 2. Maria is older.");
        text("2. Dan is 3. Eve is 4. Kim is younger.");
        text("4. Who is older?");

        assertThat(items())
                .containsExactly(
                        "1. Anna is 2. Maria is older.",
                        "2. Dan is",
                        "3. Eve is 4. Kim is younger.",
                        "4. Who is older?");
    }

    @Test
    void inTheLastLineANumberIsAnItemOnlyAfterAGapAndBeforeItsText() {
        text("1. Anna is 2. Maria is older.");
        bold("Exercise 2-The Words");
        add(EDGE, plain("1. Anna is"), plain("2.").after(GAP));

        assertThat(items()).containsExactly("1. Anna is 2. Maria is older.", "1. Anna is 2.");
    }

    @Test
    void theSecondLineOfAnItemWithTwoNumbersGoesOnWithTheLastOfThem() {
        add(EDGE, plain("1. a book"), plain("2. a pen").after(GAP));
        text("on the table");

        assertThat(items()).containsExactly("1. a book", "2. a pen on the table");
    }

    @ParameterizedTest
    @CsvSource({"0.5, false", "0.6, true"})
    void aLineSetSmallerThanTheItemIsANote(float smaller, boolean aNote) {
        text("1. Anna");
        add(EDGE, sized("a note", TEXT - smaller));
        text("2. Maria");

        assertThat(items()).containsExactly(aNote ? "1. Anna" : "1. Anna a note", "2. Maria");
        assertThat(unread()).isEmpty();
        assertThat(exercises().getFirst().body().notes())
                .extracting(line -> line.line().text())
                .containsExactlyElementsOf(aNote ? List.of("a note") : List.of());
    }

    @Test
    void theOptionsMayBeSetSmallerThanTheItem() {
        text("1. Who is Anna?");
        add(EDGE, sized("a. a teacher", TEXT - 2));
        down(-8);
        add(EDGE, sized("from the school", TEXT - 2));
        add(EDGE, sized("b. a doctor", TEXT - 2));
        add(EDGE, sized("a note", TEXT - 3));
        text("2. Who is Dan?");

        assertThat(items()).containsExactly("1. Who is Anna? [a teacher from the school | a doctor]", "2. Who is Dan?");
        assertThat(exercises().getFirst().body().notes()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"12, false", "13, true"})
    void anotherNumberAtThePlaceOfTheItemsStartsTheItemsOfSomethingElse(float further, boolean isAPart) {
        text("1. Who is Anna?");
        text("2. Who is Dan?");
        add(EDGE + further, plain("1. a cook"));
        text("and a friend");

        assertThat(items())
                .containsExactly("1. Who is Anna?", "2. Who is Dan?" + (isAPart ? " 1. a cook and a friend" : ""));
        assertThat(unread()).containsExactlyElementsOf(isAPart ? List.of() : List.of("1. a cook", "and a friend"));
    }

    @Test
    void aNumberThatHadNoRoomInTheLineBeforeIsAWordOfTheItem() {
        text("1. " + FULL_LINE + " (Part");
        near(plain("5) of it"));
        text("2. Who is Dan?");

        assertThat(items()).containsExactly("1. " + FULL_LINE + " (Part 5) of it", "2. Who is Dan?");
    }

    @Test
    void aLineWithOneWordInTheSizeOfTheItemIsAPartOfIt() {
        add(EDGE, sized("1. Anna", TEXT), sized("note", TEXT - 2));
        add(EDGE, sized("small", TEXT - 2), plain("words"));
        add(EDGE, sized("smaller", TEXT - 3));

        assertThat(items()).containsExactly("1. Anna note small words");
    }

    @ParameterizedTest
    @CsvSource({"2, true", "2.5, false"})
    void afterTheLastItemALineFurtherToTheLeftIsNotAPartOfIt(float further, boolean isAPart) {
        text("1. Anna");
        add(EDGE - further, plain("or Maria"));
        text("2. Dan");
        add(EDGE - further, plain("or Eve"));
        newPage();
        add(EDGE - further, plain("or Kim"));

        assertThat(items()).containsExactly("1. Anna or Maria", isAPart ? "2. Dan or Eve or Kim" : "2. Dan");
        assertThat(unread()).containsExactlyElementsOf(isAPart ? List.of() : List.of("or Eve", "or Kim"));
    }

    // The options

    @Test
    void theOptionsOfAnItemStandUnderItWithLetters() {
        text("1. Who is Anna?");
        add(EDGE + 10, plain("a. a teacher"));
        add(EDGE + 10, plain("b) a doctor"));
        text("2. Who is Maria?");
        add(EDGE + 10, plain("A. a teacher"));
        add(EDGE + 10, plain("B. a doctor"));

        assertThat(items())
                .containsExactly("1. Who is Anna? [a teacher | a doctor]", "2. Who is Maria? [a teacher | a doctor]");
        assertThat(unread()).isEmpty();
    }

    @Test
    void theOptionsMayStandInOneLineAndInTheLineOfTheItem() {
        text("1. Who is Anna?");
        add(EDGE + 10, plain("a. a teacher b. a doctor"));
        add(EDGE + 10, plain("c. a cook"));
        add(EDGE, plain("2. Dan is"), plain("a. here b. there").after(GAP));

        assertThat(items())
                .containsExactly("1. Who is Anna? [a teacher | a doctor | a cook]", "2. Dan is [here | there]");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "1. Anna came at 5 a. m. and b. left",
                "1. Anna / a. is here",
                "1. Anna / a. is / b.",
                "1. Anna / b. is / c. was",
                "1. Anna / a. is / c. was",
                "1. Anna / a.is / b.was"
            })
    void withoutTwoLettersInARowTheLinesAreTheTextOfTheItem(String lines) {
        for (String line : lines.split(" / ")) {
            text(line);
        }

        assertThat(items()).containsExactly(lines.replace(" / ", " "));
        assertThat(unread()).isEmpty();
    }

    @Test
    void anOptionGoesOnAsAParagraphFromTheTextAfterItsLetter() {
        text("1. Who is Anna?");
        add(EDGE + 10, plain("a. a teacher from"));
        near(EDGE + 24, plain("the school"));
        near(EDGE + 24, plain("near us"));
        text("b. a doctor from");
        near(plain("the hospital"));

        assertThat(items())
                .containsExactly("1. Who is Anna? [a teacher from the school near us | a doctor from the hospital]");
        assertThat(unread()).isEmpty();
    }

    @Test
    void theLinesThatDoNotGoOnWithAnOptionAreUnread() {
        text("1. Who is Anna?");
        text("a. a teacher");
        text("A note about teachers.");
        near(plain("The second line of it."));
        text("b. a doctor");
        text("A note about doctors.");
        text("2. Who is Dan?");

        assertThat(items()).containsExactly("1. Who is Anna? [a teacher | a doctor]", "2. Who is Dan?");
        assertThat(unread())
                .containsExactly("A note about teachers.", "The second line of it.", "A note about doctors.");
    }

    @Test
    void aLineWithWordsBeforeTheNextLetterIsUnreadAsAWhole() {
        text("1. Who is Anna?");
        text("a. a teacher");
        add(EDGE, plain("or"), plain("b. a doctor").after(GAP));

        assertThat(items()).containsExactly("1. Who is Anna? [a teacher | a doctor]");
        assertThat(unread()).containsExactly("or b. a doctor");
    }

    @Test
    void theOptionsInTwoColumnsMayGoDownward() {
        text("1. Who is Anna?");
        cells("a. a cook", "c. a teacher");
        cells("b. a doctor", "d. a driver");
        text("2. Who is Maria?");

        assertThat(items())
                .containsExactly("1. Who is Anna? [a cook | a doctor | a teacher | a driver]", "2. Who is Maria?");
        assertThat(unread()).isEmpty();
    }

    @Test
    void theSecondLinesOfOptionsInOneRowAreUnread() {
        text("1. Who is Anna?");
        cells("a. a cook from", "b. a doctor from");
        near(plain("the school"), plain("the hospital").after(GAP));

        assertThat(items()).containsExactly("1. Who is Anna? [a cook from | a doctor from]");
        assertThat(unread()).containsExactly("the school the hospital");
    }

    @Test
    void theLastOptionOfARowGoesOnUnderItself() {
        text("1. Who is Anna?");
        add(EDGE, plain("a. a cook"), plain("b. a doctor from").after(GAP));
        PdfRect place = placeOfTheLastLine();
        near(place.left() + place.width() - 61, plain("the hospital"));

        assertThat(items()).containsExactly("1. Who is Anna? [a cook | a doctor from the hospital]");
    }

    @Test
    void aColumnOfMeaningsBesideTheItemsIsUnread() {
        add(EDGE, plain("1. a cook"), plain("b. makes food").after(GAP));
        add(EDGE, plain("2. a doctor"), plain("a. helps people").after(GAP));
        text("of all ages");

        assertThat(items()).containsExactly("1. a cook", "2. a doctor");
        assertThat(unread()).containsExactly("1. a cook b. makes food", "2. a doctor a. helps people", "of all ages");
    }

    @Test
    void aTitleWithALetterBeforeTheFirstOptionIsNotAnOption() {
        text("1. Who is Anna?");
        text("A. People:");
        text("choose one");
        text("a. a cook");
        text("b. a doctor");

        assertThat(items()).containsExactly("1. Who is Anna? A. People: choose one [a cook | a doctor]");
        assertThat(unread()).isEmpty();
    }

    @Test
    void afterSuchATitleTheListMayStartInsideALine() {
        text("1. Who is Anna?");
        text("A. People:");
        cells("choose", "a. a cook");
        text("2. Who is Dan?");
        text("A. People:");
        cells("choose", "a. a cook");
        text("b. a doctor");

        assertThat(items())
                .containsExactly(
                        "1. Who is Anna? A. People: choose", "2. Who is Dan? A. People: choose [a cook | a doctor]");
        assertThat(unread()).containsExactly("choose a. a cook");
    }

    @Test
    void theSameLetterAgainInARowIsAWordOfTheOption() {
        text("1. Who is Anna?");
        cells("a. a cook", "b. a doctor", "b. a driver");

        assertThat(items()).containsExactly("1. Who is Anna? [a cook | a doctor b. a driver]");
    }

    @Test
    void aLetterOfTheOtherCaseInARowIsAWordOfTheOption() {
        text("1. Who is Anna?");
        text("a. a cook");
        cells("b. a doctor", "C. a driver");

        assertThat(items()).containsExactly("1. Who is Anna? [a cook | a doctor C. a driver]");
    }

    @Test
    void theOptionsOfTwoListsAreNotOneList() {
        add(EDGE, plain("1. Who is Anna?"), plain("B. two cats").after(GAP));
        text("a. a cook");
        text("c. a dog");

        assertThat(items()).containsExactly("1. Who is Anna?");
        assertThat(unread()).contains("a. a cook", "c. a dog");
    }

    @Test
    void smallOptionsMayStartAgainAfterATitleWithACapitalLetter() {
        text("1. Who is Anna?");
        text("A. People:");
        add(EDGE, sized("a. a cook", 8));
        add(EDGE, sized("b. a doctor", 8));

        assertThat(items()).containsExactly("1. Who is Anna? A. People: [a cook | a doctor]");
    }

    @Test
    void aTitleWithACapitalLetterAfterTwoOptionsIsNotAnOption() {
        text("1. Who?");
        add(EDGE + 20, plain("a. go"));
        add(EDGE + 20, plain("b. goes"));
        text("A. Translate.");
        text("He is at home.");

        assertThat(items()).containsExactly("1. Who? [go | goes]");
        assertThat(unread()).containsExactly("A. Translate.", "He is at home.");
    }

    @Test
    void aLargerWordOrNumberIsNotTheSizeOfTheItem() {
        text("One line of the text.");
        text("1. He ___ .");
        add(EDGE, sized("2. I", TEXT), sized("____", 12), sized("home", TEXT));
        text("and eat.");
        add(EDGE, sized("3.", 12), sized("She ___ home", TEXT));
        text("and sleeps.");

        assertThat(items()).containsExactly("1. He ___ .", "2. I ____ home and eat.", "3. She ___ home and sleeps.");
    }

    @Test
    void aNumberAloneIsLargerThanTheNoteUnderItOnAPageOfNotes() {
        text("1. He ___ .");
        text("2. She ___ .");
        newPage();
        add(EDGE, sized("3.", 9));
        for (int line = 0; line < 3; line++) {
            add(EDGE, sized("This page is shared under a licence.", 8));
        }

        assertThat(items()).hasSize(3).last().asString().startsWith("3.").doesNotContain("licence");
    }

    @Test
    void oneOfTwoWordsOfAnItemMayBeLarger() {
        text("1. He ___ .");
        add(EDGE, plain("2. Look:"), sized("STOP", 12));
        text("and go.");
        add(EDGE, plain("3."), sized("____", 12));
        text("is my friend.");

        assertThat(items()).containsExactly("1. He ___ .", "2. Look: STOP and go.", "3. ____ is my friend.");
    }

    @Test
    void anItemInsideALineMayStandCloseToItsNumber() {
        text("1.is ___ 2.go ___");
        text("3.red ___");
        text("4. x ___");

        assertThat(items()).containsExactly("1. is ___", "2. go ___", "3. red ___", "4. x ___");
    }

    @Test
    void theOptionsMayStartToTheLeftOfTheLastItem() {
        add(EDGE + 20, plain("1. Who is Anna?"));
        text("a. a cook");
        text("b. a doctor");
        text("a note");
        add(EDGE + 20, plain("about it"));

        assertThat(items()).containsExactly("1. Who is Anna? [a cook | a doctor]");
        assertThat(unread()).containsExactly("a note", "about it");
    }

    @Test
    void aBoldTitleBetweenTheItemsIsNotAPartOfThem() {
        text("1. Who is Anna?");
        bold("The friends of Anna");
        text("Read about them.");
        text("2. Who is Maria?");
        add(EDGE, inBold("3. Who is"), plain("Dan?"));
        bold("Think well.");
        text("4. Who is Eve?");

        assertThat(items()).containsExactly("1. Who is Anna?", "2. Who is Maria?", "3. Who is Dan?", "4. Who is Eve?");
        assertThat(unread()).containsExactly("The friends of Anna", "Read about them.", "Think well.");
    }

    @Test
    void aBoldLineIsAPartOfABoldItemAndOfASentenceThatGoesOn() {
        bold("1. Who is Anna?");
        bold("Think well.");
        text("2. " + FULL_LINE);
        near(inBold("questions", TEXT));
        text("3. " + FULL_LINE);
        near(inBold("Questions", TEXT));
        text("4. Who is Dan?");

        assertThat(items())
                .containsExactly(
                        "1. Who is Anna? Think well.",
                        "2. " + FULL_LINE + " questions",
                        "3. " + FULL_LINE,
                        "4. Who is Dan?");
        assertThat(unread()).containsExactly("Questions");
    }

    @Test
    void aBoldLineInsideMostOfTheItemsIsAPartOfThem() {
        for (int number = 1; number <= 3; number++) {
            text(number + ". I am sorry.");
            add(EDGE + 40, inBold("WISH"));
            text("I ____ you.");
        }

        assertThat(items())
                .containsExactly(
                        "1. I am sorry. WISH I ____ you.",
                        "2. I am sorry. WISH I ____ you.",
                        "3. I am sorry. WISH I ____ you.");
    }

    @Test
    void aBoldLineInsideTwoOfThreeItemsIsAPartOfThem() {
        for (int number = 1; number <= 3; number++) {
            text(number + ". I am sorry.");
            add(EDGE + 40, number == 3 ? plain("No") : inBold("WISH"));
        }

        assertThat(items()).containsExactly("1. I am sorry. WISH", "2. I am sorry. WISH", "3. I am sorry. No");
    }

    @Test
    void aBoldLineIsATitleWhenTheOtherItemsHaveOnlyPlainLinesInside() {
        for (int number = 1; number <= 3; number++) {
            text(number + ". I am sorry.");
            near(plain("I ____ you."));
        }
        bold("The friends of Anna");
        text("4. Who is Dan?");

        assertThat(items())
                .containsExactly(
                        "1. I am sorry. I ____ you.",
                        "2. I am sorry. I ____ you.",
                        "3. I am sorry. I ____ you.",
                        "4. Who is Dan?");
        assertThat(unread()).containsExactly("The friends of Anna");
    }

    @Test
    void anItemMayStartAtTheEndOfTheLineOfTheItemBefore() {
        text("1. I ____ 2.");
        text("You ____");
        text("3. He ____");

        assertThat(items()).containsExactly("1. I ____", "2. You ____", "3. He ____");
    }

    @ParameterizedTest
    @ValueSource(strings = {"b.", "/ b."})
    void aLetterOfTheOtherCaseInTheFirstLineOfOptionsIsNotAnOption(String second) {
        text("1. Who?");
        List<String> lines = List.of(("a. cook " + second + " doctor C. teacher").split(" / "));
        lines.forEach(this::text);
        text("2. Where?");

        assertThat(items()).containsExactly("1. Who? [cook | doctor C. teacher]", "2. Where?");
    }

    @Test
    void aLineWithALetterOfTheOtherCaseIsNotAnOptionOfTheListBeforeTheItems() {
        text("a. cook.");
        text("b. doctor.");
        text("C. teacher.");
        text("1. Who?");

        assertThat(exercises().getFirst().body().commonOptions()).containsExactly("cook.", "doctor.");
        assertThat(unread()).containsExactly("C. teacher.");
    }

    @Test
    void theTitleOfTheNextPartIsNotAnOptionWhenItsLetterIsOfTheOtherCase() {
        add(EDGE + 20, plain("1. She ___ home."));
        add(EDGE + 40, plain("a. go"));
        add(EDGE + 40, plain("b. goes"));
        near(plain("C. Translate."));
        text("He is at home.");

        assertThat(items()).containsExactly("1. She ___ home. [go | goes]");
        assertThat(unread()).containsExactly("C. Translate.", "He is at home.");
    }

    @Test
    void aNumberAloneOnItsLineIsTheNumberOfThePage() {
        text("1. Who is Anna?");
        text("1250");
        text("Is it her number?");
        text("12");
        newPage();
        text("13");
        text("Say more.");
        text("14");

        assertThat(items()).containsExactly("1. Who is Anna? 1250 Is it her number? Say more.");
        assertThat(unread()).containsExactly("12", "13", "14");
    }

    @Test
    void theFirstItemInTheHeadingIsUnread() {
        bold("Exercise 2: 1. Who is Anna?");
        text("2. Who is Maria?");

        assertThat(exercises().get(1).body().items()).isEmpty();
        assertThat(unread()).containsExactly("Exercise 2: 1. Who is Anna?", "2. Who is Maria?");
    }

    // The word bank

    @Test
    void theWordBankIsInRowsOfWordsBeforeTheFirstItem() {
        text("Use the words.");
        cells("finally", "occurred", "ice cream");
        cells("well-known", "don't");
        text("1. The accident ____ at 3.");

        ExerciseBody body = exercises().getFirst().body();
        assertThat(body.wordBank()).containsExactly("finally", "occurred", "ice cream", "well-known", "don't");
        assertThat(body.instruction()).isEqualTo("Use the words.");
        assertThat(body.unread()).isEmpty();
    }

    @Test
    void theRowsOfABankRightUnderTheInstructionAreNotAPartOfIt() {
        text("Use the words.");
        down(-8);
        cells("finally", "occurred");
        text("1. The accident ____ at 3.");

        ExerciseBody body = exercises().getFirst().body();
        assertThat(body.wordBank()).containsExactly("finally", "occurred");
        assertThat(body.instruction()).isEqualTo("Use the words.");
    }

    @Test
    void theWordsOfABankMayStandOneUnderAnother() {
        text("Use the words.");
        text("finally");
        text("occurred");
        text("1. The accident ____ at 3.");

        assertThat(exercises().getFirst().body().wordBank()).containsExactly("finally", "occurred");
    }

    @Test
    void theBankMayStandRightUnderTheHeading() {
        text("finally");
        text("in the end");
        text("occurred");
        text("item");
        text("1. The accident ____ at 3.");

        assertThat(exercises().getFirst().body().wordBank()).containsExactly("occurred", "item");
        assertThat(exercises().getFirst().body().instruction()).isEqualTo("finally");
    }

    @Test
    void aCellIsDividedFromTheOneBeforeItByAGapWiderThanOneAndAHalfSizes() {
        add(EDGE, plain("tea"), plain("milk").after(15));
        cells("in the end", "finally", "item");
        text("1. The accident ____ at 3.");

        assertThat(exercises().getFirst().body().wordBank()).containsExactly("in the end", "finally", "item");
        assertThat(exercises().getFirst().body().instruction()).isEqualTo("tea milk");
    }

    @Test
    void theLastWordOfASentenceIsNotAWordOfTheBank() {
        text(FULL_LINE);
        near(plain("questions"));
        cells("finally", "occurred");
        text("1. The accident ____ at 3.");

        ExerciseBody body = exercises().getFirst().body();
        assertThat(body.wordBank()).containsExactly("finally", "occurred");
        assertThat(body.instruction()).isEqualTo(FULL_LINE + " questions");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "finally",
                "ice cream | hot dog | tea",
                "ice cream | tea",
                "one two three four | tea | milk",
                "tea. | milk",
                "tea, | milk",
                "tea: | milk",
                "____ | milk | tea",
                "the red hat"
            })
    void theseRowsAreNotABank(String row) {
        text("Use the words.");
        cells(row.split(" \\| "));
        text("1. The accident ____ at 3.");

        assertThat(exercises().getFirst().body().wordBank()).isEmpty();
        assertThat(unread()).containsExactly(row.replace(" | ", " "));
    }

    @Test
    void theBankIsTheLongestOfTheRowsThatFollowEachOther() {
        text("Use the words.");
        cells("noun", "verb");
        text("Write them in the sentences.");
        cells("finally", "occurred", "item");
        text("See the example.");
        cells("left", "right", "up");
        text("1. The accident ____ at 3.");

        assertThat(exercises().getFirst().body().wordBank()).containsExactly("finally", "occurred", "item");
        assertThat(unread())
                .containsExactly("noun verb", "Write them in the sentences.", "See the example.", "left right up");
    }

    // The list for all the items

    @Test
    void aListWithLettersBeforeTheFirstItemIsForAllTheItems() {
        text("Match the words.");
        text("The list:");
        cells("a. a teacher", "b. a doctor");
        cells("c. a cook");
        cells("tea", "milk");
        text("1. Anna ____");

        ExerciseBody body = exercises().getFirst().body();
        assertThat(body.commonOptions()).containsExactly("a teacher", "a doctor", "a cook");
        assertThat(body.wordBank()).containsExactly("tea", "milk");
        assertThat(body.instruction()).isEqualTo("Match the words.");
        assertThat(unread()).containsExactly("The list:");
    }

    @Test
    void theListOfAnExampleIsNotForAllTheItems() {
        text("Choose the answer.");
        text("Example: Who is Dan?");
        text("a. a cook");
        text("b. a driver");
        text("1. Who is Anna?");
        text("a. a teacher");
        text("b. a doctor");

        assertThat(exercises().getFirst().body().commonOptions()).isEmpty();
        assertThat(items()).containsExactly("1. Who is Anna? [a teacher | a doctor]");
        assertThat(unread()).containsExactly("Example: Who is Dan?", "a. a cook", "b. a driver");
    }

    @Test
    void listsOfGroupsOfItemsAreUnread() {
        text("a. a cook");
        text("b. a driver");
        text("1. Who is Anna?");
        text("A. People:");
        text("a. a teacher");
        text("b. a doctor");
        text("2. Who is Dan?");

        assertThat(exercises().getFirst().body().commonOptions()).isEmpty();
        assertThat(items()).containsExactly("1. Who is Anna? A. People:", "2. Who is Dan?");
        assertThat(unread()).containsExactly("a. a cook", "b. a driver", "a. a teacher", "b. a doctor");
    }

    @ParameterizedTest
    @ValueSource(strings = {"a. tea / b. milk / a. bread / b. cheese", "a. tea / b. milk / c. water / b. cheese"})
    void severalListsBeforeTheItemsAreNotOneForAllOfThem(String lines) {
        for (String line : lines.split(" / ")) {
            text(line);
        }
        text("1. Who is Anna?");

        assertThat(exercises().getFirst().body().commonOptions()).isEmpty();
        assertThat(unread()).containsExactly(lines.split(" / "));
    }

    @Test
    void aRowOfWordsBeforeItemsWithoutGapsIsNotABank() {
        text("Tick the box.");
        cells("True", "False");
        text("1. Anna is a cook.");
        text("2. Dan is a cook.");

        assertThat(exercises().getFirst().body().wordBank()).isEmpty();
        assertThat(unread()).containsExactly("True False");
    }

    @Test
    void withoutItemsNeitherAListNorABankIsLookedFor() {
        text("Talk about the words.");
        text("a. a teacher");
        text("b. a doctor");
        cells("tea", "milk");

        ExerciseBody body = exercises().getFirst().body();
        assertThat(body.commonOptions()).isEmpty();
        assertThat(body.wordBank()).isEmpty();
        assertThat(body.items()).isEmpty();
        assertThat(body.instruction()).isEqualTo("Talk about the words.");
        assertThat(unread()).containsExactly("a. a teacher", "b. a doctor", "tea milk");
    }

    @Test
    void theLinesBetweenTheInstructionAndTheItemsAreUnread() {
        text("Answer the questions.");
        text("Example:");
        text("Who is Dan? He is a cook.");
        text("1. Who is Anna?");

        assertThat(exercises().getFirst().body().instruction()).isEqualTo("Answer the questions.");
        assertThat(unread()).containsExactly("Example:", "Who is Dan? He is a cook.");
    }

    @Test
    void theNextParagraphDoesNotGoOnWithTheTextAfterTheColon() {
        bold("Exercise 2: Read the story.");
        text("It is a short one.");
        text("1. Who is Anna?");

        assertThat(exercises().get(1).body().instruction()).isEqualTo("Read the story.");
        assertThat(unread()).containsExactly("It is a short one.");
    }

    private void cells(String... cells) {
        Part[] parts = new Part[cells.length];
        for (int cell = 0; cell < cells.length; cell++) {
            parts[cell] = plain(cells[cell]).after(GAP);
        }
        add(EDGE, parts);
    }

    /** The items of all the exercises, each with its options in brackets. */
    private List<String> items() {
        return exercises().stream()
                .flatMap(exercise -> exercise.body().items().stream())
                .map(item -> item.number() + ". " + item.text()
                        + (item.options().isEmpty() ? "" : " [" + String.join(" | ", item.options()) + "]"))
                .toList();
    }

    private List<String> unread() {
        return exercises().stream()
                .flatMap(exercise -> exercise.body().unread().stream())
                .map(line -> line.line().text())
                .toList();
    }
}
