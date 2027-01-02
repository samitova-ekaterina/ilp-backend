package io.github.samitovaekaterina.ilp.materials.parsing.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.management.ThreadMXBean;
import io.github.samitovaekaterina.ilp.materials.parsing.core.ExerciseMarking.After;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfColour;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfDocument;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfFilledRectangle;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLine;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfLink;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfRect;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Array;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ExerciseBlocksTest extends DocumentOfLines {

    // The headings

    @Test
    void aBoldWordOfTheMarkingWithANumberStartsAnExercise() {
        text("Read the story and answer.");
        bold("Exercise 3-The Story");
        text("1. Who is the teacher?");
        text("2. Where do they live?");

        List<ExerciseBlock> exercises = exercises();

        assertThat(exercises).hasSize(1);
        assertThat(exercises.getFirst().number()).isEqualTo("3");
        assertThat(exercises.getFirst().title()).isEqualTo("The Story");
        assertThat(exercises.getFirst().page()).isEqualTo(1);
        assertThat(textOf(exercises.getFirst()))
                .containsExactly("Exercise 3-The Story", "1. Who is the teacher?", "2. Where do they live?");
    }

    @Test
    void theWordInTheFontOfTheTextDoesNotStartAnExercise() {
        text("Exercise 3-The Story");
        text("1. Who is the teacher?");
        text("2. Where do they live?");

        assertThat(exercises()).isEmpty();
    }

    @Test
    void aWordLargerThanTheTextByMoreThanAPointStartsAnExerciseAndByAPointDoesNot() {
        add(EDGE, sized("Exercise 1-Larger", TEXT + 1.1f));
        text("One line.");
        add(EDGE, sized("Exercise 2-Not larger", TEXT + 1f));
        text("Another line.");
        text("One more line.");

        assertThat(headings()).containsExactly("1 | Larger");
    }

    @Test
    void onlyTheWordItselfHasToBeBold() {
        add(EDGE, plain("1.2."), inBold("Exercise"), plain("4-Verbs"));
        text("1. One");
        text("2. Two");

        assertThat(headings()).containsExactly("4 | Verbs");
    }

    @Test
    void theNumberOfASectionMayStandBeforeTheWord() {
        bold("1.2.4.1. Exercise 4-With a dot");
        text("Text one.");
        bold("4.1: Exercise 12-With a colon");
        text("Text two.");
        bold("7 Exercise 2-With one part");
        text("Text three.");

        assertThat(headings()).containsExactly("4 | With a dot", "12 | With a colon", "2 | With one part");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Do Exercise 3-now",
                "1.2.x Exercise 3-now",
                "1.2.3.Exercise 3-now",
                "1.2;  Exercise 3-now",
                ". Exercise 3-now"
            })
    void anythingElseBeforeTheWordMakesTheLineNoHeading(String line) {
        bold(line);
        text("Text one.");
        text("Text two.");

        assertThat(exercises()).isEmpty();
    }

    @Test
    void theNumberMayEndWithOneEnglishLetter() {
        bold("Exercise 5A: Write.");
        text("Text one.");
        bold("Exercise 5b-Read");
        text("Text two.");
        bold("Exercise 6a");
        text("Text three.");
        bold("Exercise 7z: Write.");
        text("Text four.");
        bold("Exercise 8Z: Write.");
        text("Text five.");

        assertThat(headings()).containsExactly("5A | ", "5b | Read", "6a | ", "7z | ", "8Z | ");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Exercise 5AB: Write.",
                "Exercise 5A1: Write.",
                "Exercise 12th: Write.",
                "Exercise 5\u00e9: Write.",
                "Exercise 5\u0434: Write.",
                "Exercise A: Write.",
                "Exercise: Write.",
                "Exercise"
            })
    void aNumberThatGoesOnWithLettersOrIsNotThereMakesTheLineNoHeading(String line) {
        bold(line);
        text("Text one.");
        text("Text two.");

        assertThat(exercises()).isEmpty();
    }

    @Test
    void afterTheNumberStandsAHyphenWithATitleOrAColonWithTextOrNothing() {
        bold("Exercise 1 - With spaces");
        text("Text one.");
        bold("Exercise 2\u2013With a dash");
        text("Text two.");
        bold("Exercise 3: Fill in the blanks, please.");
        text("Text three.");
        bold("Exercise 4:");
        text("Text four.");
        bold("Exercise 5-");
        text("Text five.");

        assertThat(headings()).containsExactly("1 | With spaces", "2 | With a dash", "3 | ", "4 | ", "5 | ");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-", "\u2010", "\u2011", "\u2012", "\u2013", "\u2014"})
    void anyDashMayStandBeforeTheTitle(String dash) {
        bold("Exercise 1 " + dash + " The Story");
        text("Text one.");

        assertThat(headings()).containsExactly("1 | The Story");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Exercise 3 is hard", "Exercise 3.", "Exercise 3 (see page 4)", "Exercise 3, 4 and 5"})
    void anythingElseAfterTheNumberMakesTheLineNoHeading(String line) {
        bold(line);
        text("Text one.");
        text("Text two.");

        assertThat(exercises()).isEmpty();
    }

    @Test
    void aHeadingThatEndsWithTheNumberTakesItsTitleFromTheNextLineInTheSameFont() {
        bold("Exercise 1");
        bold("Word Study");
        text("Look up the words.");
        bold("Exercise 2");
        text("Look up these words too.");
        bold("Exercise 3");
        add(EDGE, inBold("A Larger Line", TEXT + 0.5f));
        text("Text three.");
        bold("Exercise 4");
        add(EDGE, inBold("Nearly The Same Size", TEXT + 0.4f));
        text("Text four.");
        bold("Exercise 5");

        assertThat(headings()).containsExactly("1 | Word Study", "2 | ", "3 | ", "4 | Nearly The Same Size", "5 | ");
    }

    @Test
    void theTitleFromTheNextLineIsNotTakenForAHeadingWithAColonOrAHyphen() {
        bold("Exercise 1:");
        bold("Not a title");
        text("Text one.");
        text("Text two.");

        assertThat(headings()).containsExactly("1 | ");
    }

    @Test
    void theNextHeadingIsNotTheTitleOfTheOneBefore() {
        bold("Exercise 1");
        bold("Exercise 2");
        bold("Word Study");
        text("Text one.");
        text("Text two.");

        assertThat(headings()).containsExactly("1 | ", "2 | Word Study");
    }

    @Test
    void theFirstOfTheWordsInALineIsTheOneThatCounts() {
        add(EDGE, inBold("Exercise 3-See"), plain("Exercise 4-now"));
        text("Text one.");
        add(EDGE, plain("Exercise 5-See"), inBold("Exercise 6-now"));
        text("Text two.");
        text("Text three.");

        assertThat(headings()).containsExactly("3 | See Exercise 4-now");
    }

    @Test
    void aMarkingSaysWhatMayStandAroundTheWordAndTheNumber() {
        ExerciseMarking narrow =
                new ExerciseMarking(List.of("Zadanko"), false, false, EnumSet.of(After.TEXT_AFTER_A_COLON));
        bold("Zadanko 1: Napisz.");
        text("Text one.");
        bold("1.2. Zadanko 2: Napisz.");
        text("Text two.");
        bold("Zadanko 3A: Napisz.");
        text("Text three.");
        bold("Zadanko 4-Napisz");
        text("Text four.");
        bold("Zadanko 5");
        text("Text five.");
        bold("Exercise 6: Write.");
        text("Text six.");

        assertThat(headings(narrow)).containsExactly("1 | ");
    }

    @Test
    void eachWayOfEndingAHeadingIsAllowedByItself() {
        bold("Exercise 1: Write.");
        text("Text one.");
        bold("Exercise 2-Read");
        text("Text two.");
        bold("Exercise 3");
        text("Text three.");

        assertThat(headings(marking(After.TEXT_AFTER_A_COLON))).containsExactly("1 | ");
        assertThat(headings(marking(After.TITLE_AFTER_A_HYPHEN))).containsExactly("2 | Read");
        assertThat(headings(marking(After.END_OF_THE_LINE))).containsExactly("3 | ");
    }

    @Test
    void theMarkingThatFindsTheMostExercisesIsKeptAndOfTwoEqualOnesTheEarlier() {
        bold("Exercise 1: Write.");
        text("Text one.");
        bold("Task 1: Write.");
        text("Text two.");
        bold("Task 2: Write.");
        text("Text three.");
        ExerciseMarking exercise = ExerciseMarking.wordWithNumber(List.of("Exercise"));
        ExerciseMarking task = ExerciseMarking.wordWithNumber(List.of("Task"));
        ExerciseMarking taskAgain = ExerciseMarking.wordWithNumber(List.of("Task"));
        PdfDocument document = document();

        DocumentStructure structure =
                ExerciseBlocks.of(document, List.of(exercise, task, taskAgain), List.of(), List.of(), () -> true);

        assertThat(structure.marking()).isSameAs(task);
        assertThat(structure.exercises()).extracting(ExerciseBlock::number).containsExactly("1", "2");
        assertThat(ExerciseBlocks.of(document, List.of(taskAgain, exercise, task), List.of(), List.of(), () -> true)
                        .marking())
                .isSameAs(taskAgain);
    }

    @Test
    void aDocumentWithoutExercisesGivesNoneAndTheFirstMarking() {
        text("Text one.");
        text("Text two.");
        ExerciseMarking task = ExerciseMarking.wordWithNumber(List.of("Task"));

        DocumentStructure structure =
                ExerciseBlocks.of(document(), List.of(MARKING, task), List.of(), List.of(), () -> true);

        assertThat(structure.exercises()).isEmpty();
        assertThat(structure.marking()).isSameAs(MARKING);
    }

    @Test
    void aDocumentWithoutPagesGivesNoExercises() {
        assertThat(ExerciseBlocks.of(new PdfDocument(List.of()), List.of(MARKING), List.of(), List.of(), () -> true)
                        .exercises())
                .isEmpty();
    }

    @Test
    void noMarkingIsAMistakeOfTheOneWhoCalls() {
        PdfDocument document = new PdfDocument(List.of());
        List<ExerciseMarking> none = List.of();
        List<String> words = List.of();

        assertThatThrownBy(() -> ExerciseBlocks.of(document, none, words, words, () -> true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No marking of exercises is given");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "..."})
    void aMarkingWithoutAWordIsAMistakeOfTheOneWhoCalls(String word) {
        List<String> words = List.of(word);

        assertThatThrownBy(() -> ExerciseMarking.wordWithNumber(words))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A marking of exercises has no word");
    }

    @Test
    void theSameDocumentGivesTheSameExercisesEachTime() {
        bold("Exercise 1-The Story");
        text("Choose the right word.");
        text("1. Anna ___ a cook.");
        text("a. is");
        text("b. are");
        add(EDGE, inBold("Answer Key", TEXT + 4));
        text("Exercise 1");
        text("1. a");

        DocumentStructure first = structureOf(() -> true);
        assertThat(first.exercises().getFirst().key().answers()).hasSize(1);
        assertThat(structureOf(() -> true)).isEqualTo(first);
    }

    @Test
    void aLongDocumentIsStoppedWhenTheTimeIsOver() {
        for (int exercise = 1; exercise <= 1000; exercise++) {
            bold("Exercise " + exercise + "-The Story");
            text("1. Who?");
            text("2. Where?");
        }
        AtomicInteger asked = new AtomicInteger();
        assertThat(structureOf(() -> asked.incrementAndGet() > 0).exercises()).hasSize(1000);
        int all = asked.get();

        for (int last : new int[] {1, all / 2, all}) {
            asked.set(0);
            assertThatThrownBy(() -> structureOf(() -> asked.incrementAndGet() < last))
                    .isInstanceOf(ParsingTimeExceededException.class);
            assertThat(asked).hasValue(last);
        }
    }

    @Test
    void aPageWithoutTextAndTheLastExerciseAreNotGivenWhenTheTimeIsOver() {
        assertThatThrownBy(() -> structureOf(() -> false)).isInstanceOf(ParsingTimeExceededException.class);

        text("1");
        newPage();
        text("2");
        newPage();
        assertThatThrownBy(() -> structureOf(() -> false)).isInstanceOf(ParsingTimeExceededException.class);
    }

    // The memory grows with the work, and unlike the time it is the same on every computer.
    @Test
    void theWorkOverTwoLongLinesGrowsWithTheirLength() {
        add(EDGE, sized("x ".repeat(4000), 10));
        add(EDGE, sized("y ".repeat(4000), 11));

        assertThat(megabytesOfTheParsing()).isLessThan(100);
    }

    @Test
    void theWorkOverALongLineOfTheKeyGrowsWithItsLength() {
        add(EDGE, inBold("Answer Key", TEXT + 4));
        text("Exercise 1: 1. " + "exercise ".repeat(8000));

        assertThat(megabytesOfTheParsing()).isLessThan(150);
    }

    @Test
    void theWorkOverManySectionsOfAnswersWithoutNamesGrowsWithTheirNumber() {
        for (int exercise = 1; exercise <= 400; exercise++) {
            bold("Exercise " + exercise + " - The Story");
            text("1. x");
            bold("Answer Key");
            text("1. a");
            add(EDGE, inBold("Index", TEXT + 4));
        }
        bold("Answer Key");
        text("Exercise 1");
        text("1. z");

        assertThat(megabytesOfTheParsing()).isLessThan(100);
        assertThat(structureOf(() -> true).answersWithoutAnExercise()).hasSize(400);
        assertThat(exercises().getFirst().key().answers())
                .extracting(ExerciseAnswer::text)
                .containsExactly("z");
    }

    @Test
    void theWorkOverTheNumberOfASectionDoesNotGrowWithEveryLineAfterIt() {
        String section = "1.".repeat(8000) + "1";
        add(EDGE, inBold(section + " Answer Key", TEXT));
        text("word");
        for (int line = 0; line < 8000; line++) {
            add(EDGE, inBold("2.2 abc", TEXT + 4));
            text("word");
        }

        assertThat(megabytesOfTheParsing()).isLessThan(250);
    }

    @Test
    void theWorkOverTheLinesOfAnItemDoesNotGrowWithItsFirstLine() {
        bold("Exercise 1");
        text("1. " + "a ".repeat(8000) + "end.");
        for (int line = 0; line < 8000; line++) {
            text("Hi.");
        }
        text("2. Second.");

        assertThat(megabytesOfTheParsing()).isLessThan(200);
    }

    @Test
    void theTimeIsAskedForAfterTheLastWorkOnAPageWithoutExercises() {
        text("A line of the text.");
        AtomicInteger asked = new AtomicInteger();

        assertThat(structureOf(() -> asked.incrementAndGet() > 0).exercises()).isEmpty();
        // After the line, after its page, after the search for a heading in it and before the result.
        assertThat(asked).hasValue(4);
    }

    private long megabytesOfTheParsing() {
        ThreadMXBean thread = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = thread.getCurrentThreadAllocatedBytes();
        assertThat(before).as("the memory is counted").isPositive();
        assertThat(structureOf(() -> true)).isNotNull();
        return (thread.getCurrentThreadAllocatedBytes() - before) / 1_000_000;
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "2. Check the answer key.",
                "2. Check Answer Key",
                "Answer key on page 90",
                "Check your work (answer key, page 90)",
                "Check your work (Answer Key, page 90)",
                "Answer Key on page 90",
                "See Answer Key",
                "CHECK THE ANSWER KEY",
                "Exercise 2: Check with the answer key.",
                "Exercise 2: Check with the Answer Key",
                "Check your answers in the Answer Key.",
                "Look at the answer key",
                "2. Answer Key is on page 60.",
                "Answer Key is at the end of the book."
            })
    void aLineThatOnlySendsToTheAnswersBeforeTheNextExerciseDoesNotStartThem(String line) {
        bold("Exercise 1");
        text("1. I ___.");
        bold(line);
        bold("Exercise 2");
        text("1. They ___.");

        assertThat(headings()).startsWith("1 | ").endsWith("2 | ");
        assertThat(exercises())
                .allSatisfy(exercise -> assertThat(exercise.key().isNone()).isTrue());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "2. Check the Answer Key; 10",
                "Check the answer key.; 10",
                "Exercise 7: See the answer key; 10",
                "Check the answer key.; 14",
                "Answer Key is at the end of the book.; 14",
                "2. Answer Key is on page 60.; 14",
                "Answer Key is on p. 60.; 14",
                "Answer Key is on p 60.; 14",
                "Answer Key: P. 60.; 14",
                "Answer Key: p. 60.; 14",
                "Answer Key (pp. 60-62).; 14",
                "Use the Answer Key: 60-62.; 10",
                "Answer Key (Unit 3): 12-14.; 10",
                "Answer Key: 1.5 points.; 10",
                "See Answer Key: 60-62 in your book.; 10",
                "See Answer Key: 60-62 (workbook).; 14",
                "Answer Key is on Page 60.; 14",
                "Answer Key is on P 60.; 14",
                "Answer Key is on Pages 60-62.; 14",
                "answer key is in Unit 1.; 14",
                "See Answer Key: 5 - 7 in your book.; 10",
                "See Answer Key: 1-3 in your book.; 10",
                "See Answer Key: 1 - 3 in your book.; 14",
                "Check the Answer Key: 1-3 (workbook).; 10",
                "Answer Key: 1-3 in your book.; 10",
                "Answer Key: 1-3 in your book.; 14",
                "Answer Key is at the end of the book.; 10",
                "Exercise 7: See the answer key; 14"
            })
    void aSentenceAnItemAndAHeadingDoNotStartTheAnswersWhateverExerciseFollows(String line, float size) {
        bold("Exercise 1");
        text("1. I ___.");
        add(EDGE, inBold(line, size));
        bold("Exercise 1");
        text("1. They ___.");

        assertThat(headings()).startsWith("1 | ").endsWith("1 | ");
        assertThat(exercises())
                .allSatisfy(exercise -> assertThat(exercise.key().isNone()).isTrue());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "Answer Key: 1-3 in your book.; 14; 1. They ___. / 2. We ___.",
                "See Answer Key: 1-3 in your book.; 14; 1. They ___. / 2. We ___.",
                "Answer Key is on Page 60.; 14; 1. They ___. / 2. We ___.",
                "Answer Key: P. 60.; 14; 1. They ___. / 2. We ___.",
                "Answer Key is on P 60.; 14; 1. They ___. / 2. We ___.",
                "Answer Key is on Pages 60-62.; 14; 1. They ___. / 2. We ___.",
                "answer key is in Unit 1.; 14; 1. They ___. / 2. We ___.",
                "Answer Key: 1-3 in your book.; 14; 1. They ____.",
                "See Answer Key 1-3 in your book; 10; 1. They ___. / 2. We ___.",
                "Answer Key is on Page 60.; 14; 1. He go to school.",
                "Answer Key: P. 60.; 14; 1. He go to school.",
                "Answer Key, see Page 60.; 14; 1. He go to school.",
                "answer key is in Unit 1.; 14; 1. He go to school."
            })
    void aSentenceThatSendsToTheAnswersLeavesTheNextExerciseWithItsItems(String line, float size, String items) {
        bold("Exercise 1");
        text("1. I ___.");
        add(EDGE, inBold(line, size));
        bold("Exercise 1");
        List.of(items.split(" / ")).forEach(this::text);

        assertThat(exercises())
                .hasSize(2)
                .allSatisfy(exercise -> assertThat(exercise.key().isNone()).isTrue());
        assertThat(exercises().getLast().body().items())
                .extracting(item -> item.number() + ". " + item.text())
                .containsExactly(items.split(" / "));
        assertThat(structureOf(() -> true).answersWithoutAnExercise())
                .allSatisfy(part -> assertThat(part.number()).isEmpty());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "Answer Key for Unit 1.; am",
                "Answer Key for Unit 1.; Open answer ____",
                "Answer Key for Unit 1.; My name is ____.",
                "Answer Key:; My name is ____.",
                "Answer Key with the notes:; My name is ____.",
                "Answer Key with the notes; My name is ____.",
                "Answer Key: Is or Are.; am",
                "Answer Key: To Be (is, are).; am",
                "Answer Key: There Is, There Are.; am",
                "Answer Key: Who Is Who?; am",
                "Answer Key, Part P. Unit 2.; am",
                "Answer Key, Part P 2.; am",
                "Answer Key by P. Smith.; am",
                "Answer Key, Part P.; am",
                "Answer Key P. 1. so 2. no; am"
            })
    void aLargerTitleKeepsTheAnswersUnderItWhateverItsLastWordIs(String title, String answer) {
        bold("Exercise 1");
        text("1. I ___.");
        add(EDGE, inBold(title, 14));
        bold("Exercise 1");
        text("1. " + answer);

        assertThat(exercises())
                .singleElement()
                .satisfies(exercise -> assertThat(exercise.key().answers())
                        .extracting(ExerciseAnswer::text)
                        .containsExactly(answer));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "See Answer Key: 1-3 in your book.; 10",
                "See Answer Key: 1-3 in your book.; 14",
                "See Answer Key: 60-62 in your book.; 10",
                "See Answer Key: 1-3 in Unit 5. Check it.; 10",
                "See Answer Key: 1-3 (from 2004).; 10",
                "See Answer Key: 1-3 in Unit 4.5 now.; 10",
                "See Answer Key: 1-3 in Unit 4.; 10",
                "See Answer Key: 60-62, 63-64.; 10",
                "Check the Answer Key: 1-3 (workbook).; 10",
                "Answer Key: 1-3 in your book.; 10",
                "Answer Key: 60-62 in your book.; 14",
                "Answer Key is on p. 60.; 14",
                "Answer Key is on pp 60.; 14"
            })
    void aSentenceWithPagesDoesNotStartTheAnswersBeforeAnExerciseWithoutGapsToo(String line, float size) {
        bold("Exercise 1");
        text("1. I ___.");
        add(EDGE, inBold(line, size));
        bold("Exercise 1");
        text("1. He go to school.");

        assertThat(headings()).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Answer Key: 1 - 2 green 3. blue.",
                "Answer Key: 1-2 green, 3-4 blue.",
                "Answer Key: 1-2 (am) 3. (is)."
            })
    void aTitleWithSeveralAnswersStartsThemInTheSizeOfTheTextToo(String title) {
        bold("Exercise 1");
        text("1. I ___.");
        bold(title);
        bold("Exercise 1");
        text("1. am");

        assertThat(headings()).hasSize(1);
    }

    @Test
    void onlyTheGapsOfTheExerciseRightAfterTheLineTellThatItSends() {
        bold("Exercise 1");
        text("1. I ___.");
        bold("Unit 3 Answer Key");
        bold("Exercise 1");
        text("1. am");
        add(EDGE, inBold("Unit 4", 14));
        text("Fill in: ___");

        assertThat(headings()).containsExactly("1 | ");
        assertThat(exercises().getFirst().key().answers()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Felori is Daz 1.", "Felori iz Daz 1.", "Felori on Daz 1."})
    void aTitleOfAnswersIsToldWithoutTheWordsOfOneLanguage(String title) {
        bold("Zadanko 1");
        text("1. I ___.");
        add(EDGE, inBold(title, 14));
        bold("Zadanko 1");
        text("1. am");

        DocumentStructure structure = ExerciseBlocks.of(
                document(),
                List.of(ExerciseMarking.wordWithNumber(List.of("Zadanko"))),
                List.of("Felori"),
                List.of(),
                () -> true);
        assertThat(structure.exercises())
                .singleElement()
                .satisfies(exercise -> assertThat(exercise.key().answers()).hasSize(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Exercise 1 (page 3)", "Exercise 1, page 3:", "Exercise 1a", "Exercise 1"})
    void aDoubtfulTitleStartsTheAnswersWhateverTheirNamesLookLike(String name) {
        bold("Exercise 1");
        text("1. I ___.");
        bold("Unit 3 Answer Key");
        text("Exercise 5");
        text("1. so");
        text(name);
        text("1. am");

        assertThat(exercises()).hasSize(1);
        assertThat(structureOf(() -> true).answersWithoutAnExercise())
                .extracting(KeyPart::number)
                .startsWith("5");
    }

    @ParameterizedTest
    @ValueSource(floats = {10, 14})
    void aDoubtfulTitleWithAnswersUnderItStartsThemBeforeTheNextExerciseToo(float size) {
        bold("Exercise 1");
        text("1. I ___.");
        add(EDGE, inBold("Unit 3 Answer Key", size));
        text("1. am");
        bold("Exercise 2");
        text("1. are");

        assertThat(exercises()).hasSize(1);
        assertThat(structureOf(() -> true).answersWithoutAnExercise())
                .extracting(KeyPart::number)
                .containsExactly("", "2");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "1. They ___ ready. / 2. We ___ happy.",
                "1. ___ they ready? / 2. ___, are we?",
                "1. They .... ready. / 2. We ..... happy.",
                "1. They \u2026\u2026 ready. / 2. We \u2026\u2026.",
                "1. ----- they ready? / 2. ----- he ready?",
                "1. They ----- ready. / 2. ----- you? / 3. Are ---------------?",
                "1. They ___ ready. / 2. We are happy. / 3. You ___, he and I.",
                "1. Ready, ___ / 2. Happy: ___",
                "1. They ___ ready, / and so / are they. / 2. We ___ happy.",
                "Write am or are. / 1. They ___ ready. / 2. We ___ happy. / 1. a / 2. b / 3. c",
                "1. They ___ ready. 2. We ___ happy.",
                "1. They / ___ ready. / 2. We / ___ happy.",
                "1. A: Hi, I ___ Tom. / B: Hello, I ___ Ann. / A: How ___ you?"
            })
    void anExerciseWithPlacesToFillInEndsTheAnswersBeforeIt(String items) {
        bold("Exercise 1");
        text("1. I ___.");
        bold("Answer Key");
        bold("Exercise 1");
        text("1. am");
        bold("Exercise 1");
        List.of(items.split(" / ")).forEach(this::text);

        assertThat(headings()).containsExactly("1 | ", "1 | ");
        assertThat(exercises().getFirst().key().answers())
                .extracting(ExerciseAnswer::text)
                .containsExactly("am");
        assertThat(exercises().getLast().key().isNone()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "1. I __am__ here. / 2. You ___are___ there.",
                "1. I ___am___ here. / 2. You ___are___ there.",
                "1. a 2. ---- 3. the / 4. an 5. ------ 6. the",
                "1. go --- went / 2. be --- was",
                "1. go __ went / 2. be __ was",
                "1. go ... went / 2. be ... was",
                "1. go \u2026 went / 2. be \u2026 was",
                "1. Who ____ am / 2. is / 3. are",
                "1. ____ / 2. ____",
                "1. the, ---- / 2. ----, a",
                "1. the, ----- / 2. a, -----",
                "1. the ---- a / 2. ---- the",
                "1. Open answer ____",
                "1. am....1 / 2. are....1",
                "1. am / 2. Answers vary: ____",
                "1. am / 2. are / 1. Write ____ / 2. Write ____",
                "Write ____ here / Write ____ there / 1. am / 2. are",
                "1. Who ____ am / 2. Who ____ is / 3. are / 4. be",
                "1. My name is ____. / I live in ____. / 2. are / 3. is",
                "1. My name is ____ and I live in ____. / 2. are / 3. is",
                "1. My name is ____ and I live in ____. 2. are",
                "1. am 2. Open ____ or ____",
                "1. Who ____ am 2. is 3. are 4. Who ____ be",
                "Write ____ here / Write ____ there / 1. am",
                "1. am / 2. My name is ____ and I live in ____. / 3. is",
                "1. Who ____ am 2. is / I live in ____. / I am from ____. / 3. are / 4. be",
                "am / are / Write ____"
            })
    void answersThatOnlyLookLikePlacesToFillInStayInTheKey(String answers) {
        bold("Exercise 1");
        text("1. I ___ here.");
        bold("Answer Key");
        bold("Exercise 1");
        List.of(answers.split(" / ")).forEach(this::text);

        assertThat(headings()).containsExactly("1 | ");
        assertThat(exercises().getFirst().key().isNone()).isFalse();
    }

    @Test
    void aPlaceToFillInUnderTheNextNameIsNotOfThePartBeforeIt() {
        bold("Exercise 1");
        text("1. I ___.");
        bold("Answer Key");
        bold("Exercise 1");
        text("am");
        bold("Exercise 2");
        text("Write ____ here");
        text("Write ____ there");
        text("1. so");
        text("2. no");

        assertThat(headings()).containsExactly("1 | ");
    }

    @ParameterizedTest
    @CsvSource({"Use the Answer Key to check yourself, 1, 2", "See Answer Key, 1a, 1b", "See Answer Key, 1, 3"})
    void aLineThatSendsToTheAnswersMayStandBeforeAnyNewExercise(String line, String one, String other) {
        bold(line);
        bold("Exercise " + one);
        text("1. I ___.");
        bold(line);
        bold("Exercise " + other);
        text("1. They ___.");

        assertThat(headings()).startsWith(one + " | ").endsWith(other + " | ");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Answer Key for Units 1 and 2.",
                "Answer Key for Units 1 to 5.",
                "Answer Key for 2nd Unit.",
                "Answer Key for 1.",
                "Answer Key for Unit 1.",
                "Answer Key P1.",
                "Answer Key, Part B. 2.",
                "answer key for Unit 1.",
                "Answer Key, Page 60.",
                "ANSWER KEY, PAGES 60-62.",
                "Answer Key: 2. green 3. blue.",
                "Answer Key: 3-4. green.",
                "Answer Key: 11. green 12. blue.",
                "Answer Key: 1-a 2-b.",
                "Answer Key for Unit 1. 1-a 2-b.",
                "Answer Key: 1 - 2 green 3. blue.",
                "Answer Key: 1-2 green, 3-4 blue.",
                "Answer Key: 1-3 green.",
                "ANSWER KEY FOR UNIT 1."
            })
    void aLargerTitleOfAnswersMayEndWithADot(String title) {
        bold("Exercise 1");
        text("1. I ___.");
        add(EDGE, inBold(title, 14));
        bold("Exercise 1");
        text("1. am");

        assertThat(headings()).containsExactly("1 | ");
        assertThat(exercises().getFirst().key().answers()).hasSize(1);
    }

    @Test
    void aLargerLineThatEndsWithTheWordsStartsTheAnswersBeforeANewExerciseToo() {
        bold("Exercise 4");
        text("1. I ___.");
        add(EDGE, inBold("Unit 3 Answer Key", 14));
        bold("Exercise 5");
        text("1. so");
        bold("Exercise 4");
        text("1. am");

        assertThat(headings()).containsExactly("4 | ");
        assertThat(exercises().getFirst().key().isNone()).isFalse();
    }

    @Test
    void aLargerLineThatGoesOnAfterTheWordsSendsToTheAnswersBeforeANewExercise() {
        bold("Exercise 1");
        text("1. I ___.");
        add(EDGE, inBold("Answer Key Notes", 14));
        bold("Exercise 2");
        text("1. They ___.");

        assertThat(headings()).startsWith("1 | ").endsWith("2 | ");
    }

    @ParameterizedTest
    @CsvSource({"1A, 1a", "1a, 1A"})
    void theNumberOfAnExerciseIsNotNewInAnotherCase(String one, String other) {
        bold("Exercise " + one);
        text("1. I ___.");
        bold("Unit 3 Answer Key");
        bold("Exercise " + other);
        text("1. am");

        assertThat(headings()).containsExactly(one + " | ");
    }

    @Test
    void insideTheAnswersALineWithTheirWordsIsATitleBeforeANewExerciseToo() {
        bold("Exercise 1");
        text("1. I ___.");
        bold("Answer Key");
        text("Exercise 1");
        text("1. am");
        add(EDGE, inBold("Answer Key for Unit 2", 14));
        bold("Exercise 2");
        text("1. are");

        assertThat(headings()).containsExactly("1 | ");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Check with the answer key.",
                "See Answer Key",
                "CHECK WITH THE ANSWER KEY",
                "Complete the sentences (answer key on page 90)",
                "Fill in the gaps - answer key on page 90"
            })
    void theHeadingOfAnExerciseMaySendToTheAnswers(String instruction) {
        bold("Exercise 1");
        text("1. I ___.");
        bold("Exercise 2: " + instruction);
        text("1. They ___.");

        assertThat(headings()).containsExactly("1 | ", "2 | ");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Grammar and Vocabulary Answer Key",
                "Parts of Speech answer key",
                "Units 1 to 3 Grammar Answer Key",
                "12. Grammar Answer Key",
                "Workbook: full answer key",
                "Answer Key for Unit 1."
            })
    void aLargerTitleWithTheWordsOfAnswersStartsTheAnswersWhateverItSays(String title) {
        bold("Exercise 1");
        text("1. I ___.");
        add(EDGE, inBold(title, 14));
        text("Exercise 1");
        text("1. am");

        assertThat(exercises())
                .singleElement()
                .satisfies(exercise -> assertThat(exercise.key().answers()).hasSize(1));
    }

    @Test
    void aLargerTitleOfAnswersNeedsNoNamesAfterItAndNoExercisesBefore() {
        add(EDGE, inBold("Parts of Speech Answer Key", 14));
        text("Exercise 4");
        text("1. am");
        assertThat(structureOf(() -> true).answersWithoutAnExercise())
                .extracting(KeyPart::number)
                .containsExactly("4");

        lines = new ArrayList<>();
        bold("Exercise 1");
        text("1. I ___.");
        add(EDGE, inBold("Parts of Speech Answer Key", 14));
        text("1. am");
        assertThat(exercises().getFirst().body().items()).hasSize(1);
        assertThat(structureOf(() -> true).answersWithoutAnExercise()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Exercise 1 - Answer Key", "Exercise 1: Answer Key"})
    void theNameOfAnExerciseMayBeATitleOfItsAnswers(String title) {
        bold("Exercise 1");
        text("1. I ___.");
        bold(title);
        text("1. am");

        assertThat(exercises())
                .singleElement()
                .satisfies(exercise -> assertThat(exercise.key().answers()).hasSize(1));
    }

    @Test
    void insideTheAnswersAnotherTitleWithTheirWordsGoesOnWithThem() {
        bold("Exercise 1");
        text("1. I ___.");
        add(EDGE, inBold("Answer Key", 14));
        text("Exercise 1");
        text("1. am");
        add(EDGE, inBold("Listening and Reading Answer Key", 14));
        text("Exercise 2");
        text("1. fly");

        assertThat(structureOf(() -> true).answersWithoutAnExercise())
                .extracting(KeyPart::number)
                .containsExactly("2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Check the answer key.", "Check with the answer key"})
    void aLargerSentenceThatSendsToTheAnswersIsNotTheirTitle(String line) {
        bold("Exercise 1");
        text("1. I ___.");
        add(EDGE, inBold(line, 14));
        bold("Exercise 2");
        text("1. They ___.");

        assertThat(headings()).containsExactly("1 | ", "2 | ");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Answer Key",
                "ANSWER KEY",
                "answer key",
                "Answer Key.",
                "5. Answer Key",
                "2.11: Answer Key",
                "Appendix C: Answer Key",
                "Unit 3 Answer Key",
                "Grammar Exercises Answer Key",
                "Units 2 and 3: Answer Key",
                "Unit 3 Answer Key:",
                "Appendix C: Answer key",
                "Unit 3 answer key",
                "Answer key for Unit 1",
                "Answer key - Unit 1",
                "3. Answer Key for Unit 1",
                "Answer Key for the Exercises"
            })
    void aTitleWithTheWordsOfAnswersStartsTheAnswers(String title) {
        bold("Exercise 1");
        text("1. I ___.");
        bold(title);
        bold("Exercise 1");
        text("1. am");

        assertThat(exercises())
                .singleElement()
                .satisfies(exercise -> assertThat(exercise.key().answers()).hasSize(1));
    }

    private DocumentStructure structureOf(BooleanSupplier timeIsLeft) {
        return ExerciseBlocks.of(document(), List.of(MARKING), WORDS_OF_ANSWERS, WORDS_OF_A_REFERENCE, timeIsLeft);
    }

    @ParameterizedTest
    @ValueSource(
            classes = {
                DocumentStructure.class,
                ExerciseAnswer.class,
                ExerciseBlock.class,
                ExerciseBody.class,
                ExerciseItem.class,
                ExerciseMarking.class,
                KeyPart.class,
                TextPage.class
            })
    void aRecordKeepsACopyOfEveryListItIsGiven(Class<? extends Record> type) throws ReflectiveOperationException {
        RecordComponent[] components = type.getRecordComponents();
        Map<RecordComponent, Collection<String>> lists = new HashMap<>();
        Object[] given = new Object[components.length];
        for (int at = 0; at < given.length; at++) {
            Class<?> typeOfThePart = components[at].getType();
            // Zero, false or nothing for all that is not a list.
            given[at] = Array.get(Array.newInstance(typeOfThePart, 1), 0);
            if (Collection.class.isAssignableFrom(typeOfThePart)) {
                lists.put(components[at], typeOfThePart == Set.class ? new HashSet<>() : new ArrayList<>());
                lists.get(components[at]).add("a");
                given[at] = lists.get(components[at]);
            }
        }
        Class<?>[] types = Stream.of(components).map(RecordComponent::getType).toArray(Class<?>[]::new);
        Object made = type.getDeclaredConstructor(types).newInstance(given);
        assertThat(lists).isNotEmpty();

        for (Map.Entry<RecordComponent, Collection<String>> list : lists.entrySet()) {
            list.getValue().clear();
            assertThat((Collection<?>) list.getKey().getAccessor().invoke(made))
                    .as(list.getKey().getName())
                    .hasSize(1);
        }
    }

    @Test
    void aShortWordOfTheMarkingIsFoundAtItsOwnPlaceInTheLine() {
        add(EDGE, plain("1.2."), inBold("EX"), plain("4-Verbs"));
        text("Text one.");
        add(EDGE, inBold("1.2."), plain("EX"), inBold("5-Nouns"));
        text("Text two.");
        text("Text three.");

        assertThat(headings(ExerciseMarking.wordWithNumber(List.of("EX")))).containsExactly("4 | Verbs");
    }

    // The answer sections

    @Test
    void theTitleOfAnswersInTheFontOfTheTextEndsTheExerciseToo() {
        bold("Exercise 1: Write.");
        text("1. One");
        bold("Answer Key");
        text("2. An answer that looks like the next item");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 1. One");
    }

    @Test
    void theLinesOfAnAnswerSectionAreNotHeadingsAndItsTitleEndsTheExercise() {
        bold("Exercise 1: Write.");
        text("1. One");
        add(EDGE, inBold("Answer Key", 14));
        bold("Exercise 1: Write.");
        text("1. The answer");
        bold("Exercise 2: Read.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 1. One");
    }

    @Test
    void theTitleOfAnAnswerSectionHasToBeBoldOrLarger() {
        bold("Exercise 1: Write.");
        text("Check with the answer key.");
        bold("Exercise 2: Read.");
        text("Text two.");
        text("Text three.");

        assertThat(headings()).containsExactly("1 | ", "2 | ");
    }

    @Test
    void anAnswerSectionEndsAtATitleThatIsNotSmallerThanItsOwn() {
        add(EDGE, inBold("Answer Key", 14));
        bold("Exercise 1: Write.");
        add(EDGE, sized("A smaller title", 13.9f));
        bold("Exercise 2: Write.");
        add(EDGE, sized("A title of the same size", 14));
        bold("Exercise 3: Write.");
        text("Text three.");
        text("Text four.");
        text("Text five.");
        text("Text six.");

        assertThat(headings()).containsExactly("3 | ");
    }

    @Test
    void underATitleWithoutANumberEveryNumberedTitleIsAPartOfTheAnswers() {
        add(EDGE, inBold("Answer Key", 14));
        add(EDGE, sized("1.1 Answers of the first chapter", 16));
        bold("Exercise 1: Write.");
        add(EDGE, sized("Index", 16));
        bold("Exercise 2: Write.");
        text("Text two.");
        text("Text three.");
        text("Text four.");

        assertThat(headings()).containsExactly("2 | ");
    }

    @Test
    void underANumberedTitleOnlyTheTitlesThatContinueItsNumberAreParts() {
        add(EDGE, inBold("2.5 Answer Key", 14));
        add(EDGE, sized("2.5.1 Answers of the first chapter", 14));
        bold("Exercise 1: Write.");
        add(EDGE, sized("2.50 Not a part", 14));
        bold("Exercise 2: Write.");
        add(EDGE, inBold("3.1 Answer Key", 14));
        bold("Exercise 3: Write.");
        add(EDGE, sized("3.2 The next section", 14));
        bold("Exercise 4: Write.");
        text("Text two.");
        text("Text three.");
        text("Text four.");
        text("Text five.");

        assertThat(headings()).containsExactly("2 | ", "4 | ");
    }

    @Test
    void aSecondTitleOfAnswersInsideTheAnswersKeepsTheSizeOfTheFirst() {
        add(EDGE, inBold("Answer Key", 16));
        add(EDGE, inBold("Answer Key of Chapter 1", 12));
        bold("Exercise 1: Write.");
        add(EDGE, sized("A title", 14));
        bold("Exercise 2: Write.");
        text("Text two.");
        text("Text three.");
        text("Text four.");
        text("Text five.");

        assertThat(exercises()).isEmpty();
    }

    // The ends

    @Test
    void anExerciseEndsBeforeTheNextHeadingAndAtTheEndOfTheDocument() {
        bold("Exercise 1: Write.");
        text("1. One");
        bold("Exercise 2: Read.");
        text("1. Two");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 1. One", "Exercise 2: Read. .. The last line.");
    }

    @Test
    void anExerciseGoesOnOverThePages() {
        bold("Exercise 1: Write.");
        text("1. One");
        newPage();
        text("2. Two");
        text("3. Three");
        text("4. Four");

        ExerciseBlock exercise = exercises().getFirst();

        assertThat(exercise.page()).isEqualTo(1);
        assertThat(exercise.lines()).extracting(PageLine::page).containsExactly(1, 1, 2, 2, 2);
    }

    @Test
    void aLineInALargerFontEndsTheExercise() {
        bold("Exercise 1: Write.");
        text("1. One");
        add(EDGE, sized("The Next Chapter", TEXT + 1.1f));
        text("Text.");
        text("More text.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 1. One");
    }

    @Test
    void aLineInALargerFontEndsTheExerciseBeforeItsItemsToo() {
        bold("Exercise 1: Write.");
        text("Text of the exercise.");
        add(EDGE, inBold("The Next Chapter", TEXT + 2));
        text("Text.");
        text("More text.");
        text("And more.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. Text of the exercise.");
    }

    @Test
    void theBoldLinesRightAfterTheHeadingContinueItWhereverTheyStart() {
        text(FULL_LINE);
        bold("Exercise 1: Write the sentences");
        add(EDGE + 40, inBold("and read them aloud, please."));
        text("Text of the exercise.");
        add(EDGE + 40, inBold("A Centred Title"));
        text("Text of the next section.");
        text("More text.");

        assertThat(spans()).containsExactly("Exercise 1: Write the sentences .. Text of the exercise.");
    }

    @Test
    void aBoldTitleWithTheNumberOfASectionEndsTheExerciseEvenWhenItsNumberIsNotBold() {
        bold("Exercise 1: Write.");
        text("1. One");
        add(EDGE, plain("1.2.5."), inBold("Nouns and Infinitives"));
        text("1. An example of the section");
        text("2. Another example");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 1. One");
    }

    @Test
    void aTitleThatContinuesTheNumberOfTheExerciseIsAPartOfIt() {
        bold("1.2.5.1. Exercise 1-Verbs");
        text("1. One");
        bold("1.2.5.1.1. The first part");
        text("Text of the part.");
        bold("1.2.5.10. Another section");
        text("Text of the section.");
        text("More text.");

        assertThat(spans()).containsExactly("1.2.5.1. Exercise 1-Verbs .. Text of the part.");
    }

    @Test
    void aLineThatIsOnlyTheNumberOfASectionIsNotATitle() {
        bold("Exercise 1: Write.");
        text("Text.");
        bold("1.2.");
        bold("1.2");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void aBoldLineBeforeTheFirstItemIsAPartOfTheExercise() {
        bold("Exercise 1: Write the sentences");
        bold("in the past tense, please.");
        text("An example of a sentence.");
        bold("Now the same with these words");
        text("1. One");
        text("2. Two");
        text("3. Three");

        assertThat(spans()).containsExactly("Exercise 1: Write the sentences .. 3. Three");
    }

    @Test
    void aBoldLineAfterTheItemsEndsTheExerciseWhenTheItemsDoNotGoOn() {
        bold("Exercise 1: Write.");
        text("1. One");
        text("2. Two");
        bold("The Use of Adjectives");
        text("Adjectives describe nouns.");
        text("They stand before them.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 2. Two");
    }

    @Test
    void aBoldLineAfterTheItemsStaysWhenTheNextItemFollowsAtTheSamePlace() {
        bold("Exercise 1: Write.");
        text("1. One");
        text("2. Two");
        bold("Now with these words");
        text("A line between.");
        add(EDGE + 12, plain("3. Three"));
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void theNextItemAtAnotherPlaceDoesNotKeepTheBoldLine() {
        bold("Exercise 1: Write.");
        text("1. One");
        text("2. Two");
        bold("Rules");
        add(EDGE + 12.1f, plain("3. A rule of the section"));
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 2. Two");
    }

    @Test
    void anotherNumberAtThePlaceOfTheItemsSaysThatTheItemsAreOver() {
        bold("Exercise 1: Write.");
        text("1. One");
        text("2. Two");
        bold("Examples");
        text("1. An example");
        text("3. Three");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 2. Two");
    }

    @Test
    void anotherNumberInARowOfATableDoesNotStopTheSearchForTheNextItem() {
        bold("Exercise 1: Write.");
        text("1. One");
        text("2. Two");
        bold("Now with the table");
        add(EDGE, plain("1."), plain("walk").after(40), plain("walked").after(40));
        text("3. Three");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void theSearchForTheNextItemStopsAtASureEnd() {
        bold("Exercise 1: Write.");
        text("1. One");
        text("2. Two");
        bold("The Use of Adjectives");
        add(EDGE, sized("The Next Chapter", 14));
        text("3. Three");
        text("The last line.");
        text("One more line.");
        text("And one more.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 2. Two");
    }

    @Test
    void aBoldLineNotAtTheLeftEdgeOfTheExerciseIsATitle() {
        bold("Exercise 1: Write.");
        add(EDGE + 12, inBold("Still at the edge"));
        text("Text.");
        add(EDGE + 12.1f, inBold("A Centred Title"));
        text("Text of the next section.");
        text("More text.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. Text.");
    }

    @Test
    void aBoldLineToTheLeftOfTheExerciseIsATitleToo() {
        add(EDGE + 30, inBold("Exercise 1: Write."));
        add(EDGE + 30, plain("Text."));
        add(EDGE, inBold("A Title At The Margin"));
        text("Text of the next section.");
        text("More text.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. Text.");
    }

    @Test
    void aBoldLineSetInColumnsIsARowOfATableOrOfAWordBank() {
        bold("Exercise 1: Write.");
        text("1. One");
        text("2. Two");
        add(EDGE + 40, inBold("walk"), inBold("talk").after(15.1f), inBold("sing"));
        text("Say more.");
        add(EDGE + 40, inBold("walk"), inBold("talk").after(15f), inBold("sing"));
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. Say more.");
    }

    @Test
    void theGapOfColumnsIsMeasuredByTheLargestFontOfTheLine() {
        bold("Exercise 1: Write.");
        text("1. One");
        add(EDGE + 40, inBold("walk", 8), inBold("talk", TEXT).after(15.1f));
        add(EDGE + 40, inBold("walk", TEXT + 0.5f), inBold("talk", 8).after(15.5f));
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. walk talk");
    }

    @Test
    void theNumberOfTheLineThatEndedTheExerciseIsNotTheNextOne() {
        bold("Exercise 1");
        text("1. One");
        text("2. Two");
        bold("9. Words");
        text("1. When?");

        assertThat(exercises()).singleElement().matches(ExerciseBlock::isCutOff);
    }

    @Test
    void aTitleInsideTheSectionOfTheExerciseDoesNotHideThatItWasCutOff() {
        bold("1.2.5.1. Exercise 1");
        text("1. One");
        text("2. Two");
        bold("Part B");
        bold("1.2.5.1.1. Words");
        text("1. When?");

        assertThat(exercises()).singleElement().matches(ExerciseBlock::isCutOff);
    }

    @Test
    void theItemsMayBeLetters() {
        bold("Exercise 1: Write.");
        bold("A. Can or cannot");
        text("He ___ swim.");
        bold("B. Will or will not");
        text("She ___ come.");
        bold("c) Should");
        text("They ___ go.");
        bold("E. Not the next letter");
        text("Text of the next section.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. They ___ go.");
    }

    @Test
    void aLetterIsASignOfAnItemOnlyWithADotOrABracketAndASpaceAfterIt() {
        bold("Exercise 1: Write.");
        bold("A. First part");
        text("1. One");
        bold("B: With a colon");
        text("1. Two");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 1. One");
    }

    @Test
    void aBoldLineIsKeptWhenTheNextLetterFollowsIt() {
        bold("Exercise 1: Write.");
        text("a. first");
        text("b. second");
        bold("Now these");
        text("c. third");
        bold("And these");
        add(EDGE + 20, plain("d. not at the place of the letters"));
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. c. third");
    }

    @Test
    void theFirstLetterInARowOfATableIsNotAnItem() {
        bold("Exercise 1: Write.");
        add(EDGE, plain("a."), plain("walk").after(40));
        text("Text.");
        bold("A bold line before any item");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void twoItemsInOneLineCountBoth() {
        bold("Exercise 1: Write.");
        add(EDGE, plain("1. walk"), plain("2. talk").after(60));
        bold("More verbs");
        add(EDGE, plain("3. sing"), plain("4. swim").after(60));
        bold("And more");
        text("5. run");
        bold("The Use of Verbs");
        text("4. Not the next item");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 5. run");
    }

    @Test
    void aNumberInsideALineIsAnItemOnlyWhenItIsTheNextOneAndAWordOfItsOwn() {
        bold("Exercise 1: Write.");
        add(EDGE, plain("1. walk 3. talk 2.5 sing (2) run"));
        bold("More verbs");
        text("2. sing");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void theItemsStartWithOneAndGoOnByOne() {
        bold("Exercise 1: Write.");
        text("2. Not the first item");
        bold("Still before the items");
        text("1. One");
        text("3. Not the next item");
        bold("The Use of Verbs");
        text("3. Not at all");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 3. Not the next item");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2) Two", "2."})
    void anItemIsANumberWithADotOrABracket(String item) {
        bold("Exercise 1: Write.");
        text("1. One");
        bold("Now these");
        text(item);
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2 Two", "2.5 Two", "2: Two", "2", "0002. Two", "Two 2."})
    void aNumberOfAnotherKindIsNotAnItem(String line) {
        bold("Exercise 1: Write.");
        text("1. One");
        bold("The Use of Verbs");
        text(line);
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 1. One");
    }

    @Test
    void aNumberOfThreeDigitsIsAnItem() {
        bold("Exercise 1: Write.");
        text("1. One");
        for (int item = 2; item <= 100; item++) {
            text(item + ". An item");
        }
        bold("Now the last one");
        text("101. The last item");

        assertThat(exercises().getFirst().lines()).hasSize(103);
    }

    @Test
    void theCaptionOfAnEmbeddedVideoIsNotATitle() {
        bold("Exercise 1: Watch.");
        text("1. One");
        add(EDGE, sized("5 Signs of a Video", 14));
        onADarkLink(new PdfColour(40, 40, 39));
        text("2. Two");
        add(EDGE + 60, inBold("Another Video"));
        onADarkLink(new PdfColour(0, 0, 0));
        text("3. Three");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Watch. .. The last line.");
    }

    @Test
    void aLargerLineOnADarkBackgroundWithoutALinkOrOnALinkWithoutItIsATitle() {
        bold("Exercise 1: Watch.");
        text("1. One");
        add(EDGE, sized("A Title On A Dark Band", 14));
        filled.add(new PdfFilledRectangle(placeOfTheLastLine(), new PdfColour(0, 0, 0)));
        text("Text.");
        bold("Exercise 2: Watch.");
        text("1. One");
        add(EDGE, sized("A Title That Is A Link", 14));
        links.add(new PdfLink("https://example.org", placeOfTheLastLine()));
        text("Text.");
        text("More text.");
        text("And more.");

        assertThat(spans()).containsExactly("Exercise 1: Watch. .. 1. One", "Exercise 2: Watch. .. 1. One");
    }

    @Test
    void aBackgroundThatIsNotDarkOrIsARuleOrAPatternMakesNoCaption() {
        bold("Exercise 1: Watch.");
        text("1. One");
        add(EDGE, sized("A Title On A Grey Band", 14));
        onADarkLink(new PdfColour(40, 40, 40));
        text("Text.");
        bold("Exercise 2: Watch.");
        text("1. One");
        add(EDGE, sized("A Title On A Pattern", 14));
        onADarkLink(null);
        text("Text.");
        bold("Exercise 3: Watch.");
        text("1. One");
        add(EDGE, sized("A Title Over A Rule", 14));
        PdfRect place = placeOfTheLastLine();
        links.add(new PdfLink("https://example.org", place));
        filled.add(new PdfFilledRectangle(
                new PdfRect(place.left(), place.top() + place.height() / 2 - 1.5f, place.width(), 3),
                new PdfColour(0, 0, 0)));
        text("Text.");
        text("More text.");
        text("And more.");
        text("And more again.");

        assertThat(spans())
                .containsExactly(
                        "Exercise 1: Watch. .. 1. One", "Exercise 2: Watch. .. 1. One", "Exercise 3: Watch. .. 1. One");
    }

    @Test
    void aBackgroundBesideTheLineMakesNoCaption() {
        bold("Exercise 1: Watch.");
        text("1. One");
        add(EDGE, sized("A Title", 14));
        PdfRect place = placeOfTheLastLine();
        links.add(new PdfLink("https://example.org", place));
        filled.add(new PdfFilledRectangle(
                new PdfRect(place.left() + place.width() / 2 + 0.1f, place.top(), 100, place.height()),
                new PdfColour(0, 0, 0)));
        filled.add(new PdfFilledRectangle(
                new PdfRect(place.left() - 100, place.top(), 100 + place.width() / 2 - 0.1f, place.height()),
                new PdfColour(0, 0, 0)));
        filled.add(new PdfFilledRectangle(
                new PdfRect(place.left(), place.top() + place.height() / 2 + 0.1f, place.width(), 20),
                new PdfColour(0, 0, 0)));
        filled.add(new PdfFilledRectangle(
                new PdfRect(place.left(), place.top() - 20, place.width(), 20 + place.height() / 2 - 0.1f),
                new PdfColour(0, 0, 0)));
        text("Text.");
        text("More text.");
        text("And more.");

        assertThat(spans()).containsExactly("Exercise 1: Watch. .. 1. One");
    }

    @Test
    void aBackgroundThatJustReachesTheMiddleOfTheLineMakesACaption() {
        bold("Exercise 1: Watch.");
        text("1. One");
        add(EDGE, sized("A Video", 14));
        PdfRect place = placeOfTheLastLine();
        float x = place.left() + place.width() / 2;
        float y = place.top() + place.height() / 2;
        links.add(new PdfLink("https://example.org", new PdfRect(x, y, 50, 50)));
        filled.add(new PdfFilledRectangle(new PdfRect(x - 50, y - 50, 50, 50), new PdfColour(0, 0, 0)));
        text("Text.");
        text("More text.");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Watch. .. The last line.");
    }

    @Test
    void twoBoldLinesBeforeTheNextItemAreBothKept() {
        bold("Exercise 1: Write.");
        text("1. One");
        bold("Now with these words");
        bold("and with these too");
        text("2. Two");
        bold("The Use of Verbs");
        text("Text of the next section.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 2. Two");
    }

    @Test
    void aBoldLineAwayFromTheEdgeStaysWhenTheItemsGoOnAfterIt() {
        bold("Exercise 1: Write.");
        text("1. One");
        add(EDGE + 40, inBold("WISH"));
        text("2. Two");
        text("3. Three");
        add(EDGE + 40, inBold("The Use of Verbs"));
        text("Text of the next section.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 3. Three");
    }

    @Test
    void beforeTheFirstItemABoldLineAwayFromTheEdgeIsATitleEvenWhenItemsFollow() {
        bold("Exercise 1: Talk about it.");
        text("Work in pairs.");
        add(EDGE + 40, inBold("The Use of Verbs"));
        text("1. One");
        text("2. Two");

        assertThat(spans()).containsExactly("Exercise 1: Talk about it. .. Work in pairs.");
    }

    @ParameterizedTest
    @CsvSource({"2.1, I ___ here.", "2.1, I am here.", "2, I ___ here."})
    void aBoldLineStaysInTheLastItemWhenEachItemBeforeHadOne(float further, String after) {
        givenWords(further, 1, after);

        assertThat(spans()).containsExactly("Exercise 1: Write. .. " + after);
    }

    @Test
    void atTheEdgeABoldLineBeforeTextWithoutAGapIsATitle() {
        givenWords(2, 1, "I am here.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 3. Three");
    }

    @Test
    void aBoldLineMoreThanTheItemsBeforeHadIsATitle() {
        givenWords(40, 2, "I ___ here.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. WISH");
    }

    @Test
    void aBoldLineAtTheVeryEndIsATitle() {
        bold("Exercise 1: Write.");
        for (int number = 1; number <= 3; number++) {
            bold("More");
            text(number + ". One");
        }
        bold("The Use of Verbs");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 3. One");
    }

    @Test
    void aBoldLineThatOneOfTheItemsBeforeDidNotHaveIsATitle() {
        bold("Exercise 1: Write.");
        text("1. One");
        text("2. Two");
        add(EDGE + 40, inBold("LIKE"));
        text("3. Three");
        add(EDGE + 40, inBold("The Use of Verbs"));
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 3. Three");
    }

    private void givenWords(float further, int boldLines, String after) {
        bold("Exercise 1: Write.");
        text("1. One");
        add(EDGE + 40, inBold("HOPE"));
        add(EDGE + 40, inBold("WANT"));
        text("2. Two");
        add(EDGE + 40, inBold("LIKE"));
        text("a. one");
        text("b. two");
        text("3. Three");
        for (int line = 0; line < boldLines; line++) {
            add(EDGE + further, inBold("WISH"));
        }
        text(after);
    }

    @Test
    void oneItemBeforeTheLastTellsWhereABoldLineBelongsToo() {
        bold("Exercise 1: Write.");
        text("1. One");
        add(EDGE + 40, inBold("LIKE"));
        text("2. Two");
        add(EDGE + 40, inBold("WISH"));
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void theBoldEndOfASentenceIsNotATitle() {
        bold("Exercise 1: Write.");
        text("1. " + FULL_LINE);
        bold("questions");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void aBoldItemMayTakeTwoLines() {
        text(FULL_LINE);
        bold("Exercise 1: Write.");
        bold("1. " + FULL_LINE);
        near(EDGE + 20, inBold("questions about them?"));
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void aBoldItemIsStillAnItem() {
        bold("Exercise 1: Write.");
        text("1. One");
        bold("2. Two, in bold");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void aBoldLineIsKeptWhenTheFirstNumberFollowsTheLetters() {
        bold("Exercise 1: Write.");
        text("a. first part");
        bold("Now the sentences");
        text("1. One");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void afterItemsWithLettersABoldLineEndsTheExerciseWhenNoLetterFollows() {
        bold("Exercise 1: Write.");
        text("a. first");
        text("b.");
        bold("The Use of Verbs");
        text("Text of the next section.");
        text("More text.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. b.");
    }

    @Test
    void aLetterAloneOnALineIsAnItem() {
        bold("Exercise 1: Write.");
        text("a. first");
        bold("Now this");
        text("b.");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void aBoldLineLargerThanTheTextByAPointIsNotALargerLine() {
        bold("Exercise 1: Write.");
        text("Text of the exercise.");
        add(EDGE, inBold("Larger by a point", TEXT + 1f));
        text("The last line.");
        text("One more line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. One more line.");
    }

    @Test
    void aLineThatStartsWithADotIsNotANumberedTitle() {
        bold("Exercise 1: Write.");
        text("Text of the exercise.");
        bold(".5 and other numbers");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    // What the tests are made of

    // What the independent check of the ends asked for

    @ParameterizedTest
    @ValueSource(strings = {"1. The Past Tense", "A. Irregular Verbs"})
    void aLargerLineEndsTheExerciseEvenWhenItStartsLikeItsFirstItem(String title) {
        bold("Exercise 1: Discuss with a partner.");
        text("Talk about your weekend.");
        add(EDGE, sized(title, 16));
        text("Text of the chapter.");
        text("More text of the chapter.");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Discuss with a partner. .. Talk about your weekend.");
    }

    @Test
    void aLargerLineEndsTheExerciseEvenWhenItStartsLikeItsNextItem() {
        bold("Exercise 1: Write.");
        text("1. One");
        text("2. Two");
        add(EDGE, sized("3. Nouns", 16));
        text("Text of the chapter.");
        text("4. Not an item of the exercise");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 2. Two");
    }

    @Test
    void aLargerLineRightAfterTheHeadingEndsTheExercise() {
        bold("Exercise 1: Discuss with a partner.");
        add(EDGE, sized("Chapter 2", 18));
        text("Text of the chapter.");
        text("More text of the chapter.");
        text("The last line.");

        assertThat(spans())
                .containsExactly("Exercise 1: Discuss with a partner. .. Exercise 1: Discuss with a partner.");
    }

    @Test
    void aLargerBoldLineRightAfterABoldHeadingEndsTheExerciseToo() {
        bold("Exercise 1: Discuss with a partner.");
        bold("Work in pairs.");
        add(EDGE, inBold("Chapter 2", 18));
        text("Text of the chapter.");
        text("More text of the chapter.");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Discuss with a partner. .. Work in pairs.");
    }

    @Test
    void aLargerLineSetLikeTheHeadingBelongsToItAndTheNextLargerOneDoesNot() {
        add(EDGE, sized("Exercise 1", 14));
        add(EDGE, sized("The Title", 14));
        add(EDGE, sized("Chapter 2", 18));
        text("Text of the chapter.");
        text("More text of the chapter.");
        text("Even more text.");
        text("The last line.");

        assertThat(headings()).containsExactly("1 | The Title");
        assertThat(spans()).containsExactly("Exercise 1 .. The Title");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1. Denial is the refusal to accept fact. (Paragraph 2)", "1. Add 1 and 2."})
    void aNumberInTheTextOfAnItemDoesNotHideTheNextItem(String item) {
        bold("Exercise 1: Write.");
        text(item);
        bold("Now these");
        text("2. Two");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void theSecondItemOfALineEndsWithItsSign() {
        bold("Exercise 1: Write.");
        add(EDGE, plain("1. walk"), plain("2.a talk").after(60));
        bold("More verbs");
        text("2. sing");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void aBoldLineBeforeAPartOfTheExerciseIsKeptWhenTheItemsGoOnAfterThePart() {
        bold("1.2.5.1. Exercise 1-Verbs");
        text("1. One");
        bold("Now these");
        bold("1.2.5.1.1. The first part");
        text("2. Two");
        text("The last line.");

        assertThat(spans()).containsExactly("1.2.5.1. Exercise 1-Verbs .. The last line.");
    }

    @Test
    void theSearchForTheNextItemStopsAtTheNextHeading() {
        bold("Exercise 1: Write.");
        text("1. One");
        bold("The Use of Verbs");
        bold("Exercise 2: Write.");
        text("2. Two");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 1. One", "Exercise 2: Write. .. The last line.");
    }

    @Test
    void theSearchForTheNextItemStopsAtTheTitleOfAnswers() {
        bold("Exercise 1: Write.");
        text("1. One");
        bold("Notes");
        bold("Answer Key");
        text("2. Two");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 1. One");
    }

    @Test
    void theSearchForTheNextItemStopsAtANumberedTitleOfAnotherSection() {
        bold("Exercise 1: Write.");
        text("1. One");
        bold("Notes");
        bold("1.2.5. Nouns and Infinitives");
        text("2. Two");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 1. One");
    }

    @Test
    void aLineInTheFontOfTheTextDoesNotStopTheSearchForTheNextItem() {
        bold("Exercise 1: Write.");
        text("1. One");
        bold("Now these");
        text("1.2 is a number in the text");
        text("2. Two");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void theCaptionOfAVideoDoesNotStopTheSearchForTheNextItem() {
        bold("Exercise 1: Watch.");
        text("1. One");
        bold("Watch the video");
        add(EDGE, sized("Signs of a Video", 14));
        onADarkLink(new PdfColour(0, 0, 0));
        text("2. Two");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Watch. .. The last line.");
    }

    @Test
    void aNumberedTitleEndsTheExerciseBeforeItsFirstItemToo() {
        bold("Exercise 1: Write.");
        text("Text before the items.");
        add(EDGE, plain("1.2.5."), inBold("Nouns and Infinitives"));
        text("Text of the section.");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. Text before the items.");
    }

    @Test
    void aLineWithOneBoldWordIsNotABoldLine() {
        bold("Exercise 1: Write.");
        text("1. One");
        add(EDGE, inBold("Note"), plain("that the line goes on in the font of the text"));
        text("Text after the note.");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void aNumberSetFurtherRightIsNotTheNextItem() {
        bold("Exercise 1: Write.");
        text("1. One");
        add(EDGE + 30, plain("2. a number in a quotation"));
        bold("Now these");
        text("2. Two");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void aLetterSetFurtherRightIsNotTheNextItem() {
        bold("Exercise 1: Write.");
        text("a. first");
        add(EDGE + 30, plain("b. a letter in a quotation"));
        bold("Now these");
        text("b. second");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void aWrongNumberSetFurtherRightDoesNotStopTheSearchForTheNextItem() {
        bold("Exercise 1: Write.");
        text("1. One");
        bold("Now these");
        add(EDGE + 30, plain("5. a number in a quotation"));
        text("2. Two");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void thePlaceOfTheNumbersIsThePlaceOfTheFirstOfThem() {
        bold("Exercise 1: Write.");
        text("1. One");
        add(EDGE + 10, plain("2. Two"));
        bold("The Use of Verbs");
        add(EDGE + 20, plain("3. Further right than the first by more than the edge allows"));
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 2. Two");
    }

    @Test
    void thePlaceOfTheLettersIsThePlaceOfTheFirstOfThem() {
        bold("Exercise 1: Write.");
        text("a. first");
        add(EDGE + 10, plain("b. second"));
        bold("The Use of Verbs");
        add(EDGE + 20, plain("c. further right than the first by more than the edge allows"));
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. b. second");
    }

    @Test
    void aLetterWithoutASpaceAfterItsSignIsNotAnItem() {
        bold("Exercise 1: Write.");
        text("a. first");
        bold("The Use of Verbs");
        text("b.c. is not the next letter");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. a. first");
    }

    @Test
    void aNumberThatIsNotTheNextOneIsNotCounted() {
        bold("Exercise 1: Write.");
        text("1. One");
        text("3. Not the next item");
        bold("Now these");
        text("2. Two");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void theWordOfTheMarkingIsAWholeWordInAnyCase() {
        bold("EXERCISE 1: Write.");
        text("Text one.");
        bold("exercise 2-Small letters");
        text("Text two.");
        bold("Exercises 3: Not the word");
        text("Text three.");
        bold("Preexercise 4: Not the word either");
        text("Text four.");

        assertThat(headings()).containsExactly("1 | ", "2 | Small letters");
    }

    @Test
    void aTitleOfAnswersWithANumberOfOnePartHasOnlyItsOwnParts() {
        add(EDGE, inBold("5 Answer Key", 14));
        bold("Exercise 1: Write.");
        add(EDGE, sized("5.1 Answers of the first chapter", 14));
        bold("Exercise 2: Write.");
        add(EDGE, sized("6.1 The next section", 14));
        bold("Exercise 3: Write.");
        text("Text two.");
        text("Text three.");
        text("Text four.");
        text("Text five.");

        assertThat(headings()).containsExactly("3 | ");
    }

    @Test
    void aBoldLineInTheSizeOfTheTextDoesNotEndTheAnswers() {
        bold("Answer Key");
        bold("Exercise 1: Write.");
        bold("A bold line in the size of the text");
        bold("Exercise 2: Write.");
        text("Text two.");
        text("Text three.");

        assertThat(exercises()).isEmpty();
    }

    @Test
    void aLineWithOneLargerWordDoesNotEndTheAnswers() {
        add(EDGE, inBold("Answer Key", 14));
        bold("Exercise 1: Write.");
        add(EDGE, plain("A line with"), sized("one", 14), plain("larger word"));
        bold("Exercise 2: Write.");
        text("Text two.");
        text("Text three.");
        text("Text four.");

        assertThat(exercises()).isEmpty();
    }

    @Test
    void aSecondTitleOfAnswersInsideTheAnswersKeepsTheNumberOfTheFirst() {
        add(EDGE, inBold("2.5 Answer Key", 14));
        add(EDGE, inBold("Answer Key of the unit", 14));
        bold("Exercise 1: Write.");
        add(EDGE, sized("3.2 The next section", 14));
        bold("Exercise 2: Write.");
        text("Text two.");
        text("Text three.");
        text("Text four.");
        text("Text five.");

        assertThat(headings()).containsExactly("2 | ");
    }

    @Test
    void twoItemsInOneLineNeedNoWideGapBetweenThem() {
        bold("Exercise 1: Write.");
        text("1. dress ________ 2. city ________");
        bold("More nouns");
        text("3. knife ________ 4. wife ________");
        bold("And more");
        text("5. hour ________");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void theNextItemGoesOnFromTheStartOfTheLastLineOrFromANumberInsideIt() {
        bold("Exercise 1: Write.");
        text("1. dress ________ 2. city ________");
        bold("More nouns");
        text("2. knife ________");
        bold("The Use of Nouns");
        text("4. Not the next item");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 2. knife ________");
    }

    @Test
    void aNumberAfterTheLastOneInsideTheLineByMoreThanOneIsNotTheNextItem() {
        bold("Exercise 1: Write.");
        text("1. dress ________ 2. city ________");
        bold("The Use of Nouns");
        text("4. Not the next item");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 1. dress ________ 2. city ________");
    }

    @Test
    void theSameNumberAgainIsNotTheNextItem() {
        bold("Exercise 1: Write.");
        text("1. One");
        bold("Examples");
        text("1. An example");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. 1. One");
    }

    @Test
    void theCaptionOfAVideoIsNotTheNextItemWhateverItStartsWith() {
        bold("Exercise 1: Watch.");
        text("1. One");
        text("2. Two");
        bold("Now watch");
        add(EDGE, sized("3. A Video About Verbs", 14));
        onADarkLink(new PdfColour(0, 0, 0));
        text("Text about the video.");
        bold("The Use of Adjectives");
        text("Text of the section.");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Watch. .. 2. Two");
    }

    @ParameterizedTest
    @CsvSource({
        "Exercise 3-Error Analysis of the, 3 | Error Analysis of the Present Perfect and the Past",
        "Exercise 3: Error Analysis of the, '3 | '",
        "Exercise 3, 3 | Present Perfect and the Past"
    })
    void aHeadingInALargerFontMayTakeSeveralLines(String start, String heading) {
        add(EDGE, sized(start, 14));
        add(EDGE, sized("Present Perfect", 14));
        add(EDGE, sized("and the Past", 14));
        text("Correct the sentences.");
        text("1. One");
        text("2. Two");
        text("The last line.");

        assertThat(headings()).containsExactly(heading);
        assertThat(spans()).containsExactly(start + " .. The last line.");
    }

    @Test
    void theNextHeadingInTheSameLargerFontIsNotAPartOfTheTitle() {
        for (int line = 1; line < 4; line++) {
            text("A line of the text before.");
        }
        add(EDGE, sized("Exercise 1-Reading", 14));
        add(EDGE, sized("Exercise 2-Writing", 14));

        assertThat(headings()).containsExactly("1 | Reading", "2 | Writing");
    }

    @Test
    void theTitleOnTheNextLineMayStartWithANumberOfTwoParts() {
        add(EDGE, sized("Exercise 1", 14));
        add(EDGE, sized("2.5 Million Visitors", 14));
        text("Read the text.");
        text("1. One");
        text("The last line.");

        assertThat(headings()).containsExactly("1 | 2.5 Million Visitors");
        assertThat(spans()).containsExactly("Exercise 1 .. The last line.");
    }

    @Test
    void aTitleOfTwoLinesMayHaveWordsOfTheSizeOfTheTextInTheFirst() {
        add(EDGE, sized("Exercise 1", 14));
        add(EDGE, sized("The Story of", 14), plain("(page 5)"));
        add(EDGE, sized("a Small Town", 14));
        text("Read the text.");
        text("1. One");
        text("2. Two");
        text("The last line.");

        assertThat(headings()).containsExactly("1 | The Story of (page 5) a Small Town");
        assertThat(spans()).containsExactly("Exercise 1 .. The last line.");
    }

    @Test
    void theCaptionOfAVideoIsNotAPartOfTheTitle() {
        add(EDGE, sized("Exercise 1-The Story", 14));
        add(EDGE, sized("A Video About Towns", 14));
        onADarkLink(new PdfColour(0, 0, 0));
        text("Watch the video.");
        text("1. One");
        text("The last line.");

        assertThat(headings()).containsExactly("1 | The Story");
        assertThat(spans()).containsExactly("Exercise 1-The Story .. The last line.");
    }

    @Test
    void aBoldLineOfTheSizeOfTheTextIsNotAPartOfTheTitle() {
        bold("Exercise 1-The Story");
        bold("Read and answer.");
        text("1. One");
        text("The last line.");

        assertThat(headings()).containsExactly("1 | The Story");
        assertThat(spans()).containsExactly("Exercise 1-The Story .. The last line.");
    }

    @Test
    void theTitleOfAnswersInTheSameLargerFontIsNotTheTitleOfTheExercise() {
        for (int line = 1; line < 4; line++) {
            text("A line of the text before.");
        }
        add(EDGE, sized("Exercise 1", 14));
        add(EDGE, sized("Answer Key", 14));
        text("1. An answer");

        assertThat(headings()).containsExactly("1 | ");
        assertThat(spans()).containsExactly("Exercise 1 .. Exercise 1");
    }

    @Test
    void aLargerLineWithTheNumberOfAnotherSectionDoesNotGoOnWithTheHeading() {
        add(EDGE, sized("4.2: Exercise 13-Writing", 13.5f));
        add(EDGE, sized("5.1: Grammar Presentation", 13.5f));
        text("Text of the section.");
        text("More text of the section.");
        text("Even more text.");
        text("The last line.");

        assertThat(headings()).containsExactly("13 | Writing");
        assertThat(spans()).containsExactly("4.2: Exercise 13-Writing .. 4.2: Exercise 13-Writing");
    }

    @Test
    void afterAPartOfTheExerciseALargerLineNoLongerGoesOnWithTheHeading() {
        add(EDGE, sized("1.2: Exercise 13-Writing", 14));
        add(EDGE, sized("1.2.1: Before the Text", 14));
        add(EDGE, sized("Grammar Presentation", 14));
        text("Text of the section.");
        text("More text of the section.");
        text("Even more text.");
        text("The last line.");

        assertThat(spans()).containsExactly("1.2: Exercise 13-Writing .. 1.2.1: Before the Text");
    }

    @Test
    void aLineThatNamesAnEarlierNumberDoesNotSetTheItemsBack() {
        bold("Exercise 1: Write.");
        text("1. dress ________ 2. city ________ 3. knife ________");
        text("2. is done for you as an example.");
        text("4. wife ________");
        bold("More nouns");
        text("5. hour ________");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Write. .. The last line.");
    }

    @Test
    void theCaptionOfAVideoIsNotTheNextItemWithALetterEither() {
        bold("Exercise 1: Watch.");
        text("A. One");
        text("B. Two");
        bold("Now watch");
        add(EDGE, sized("C. A Video About Verbs", 14));
        onADarkLink(new PdfColour(0, 0, 0));
        text("Text about the video.");
        bold("The Use of Adjectives");
        text("Text of the section.");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Watch. .. B. Two");
    }

    @Test
    void theNumberInTheCaptionOfAVideoDoesNotStopTheSearchForTheNextItem() {
        bold("Exercise 1: Watch.");
        text("1. One");
        bold("Now watch");
        add(EDGE, sized("7. A Video About Verbs", 14));
        onADarkLink(new PdfColour(0, 0, 0));
        text("2. Two");
        text("The last line.");

        assertThat(spans()).containsExactly("Exercise 1: Watch. .. The last line.");
    }

    // The instructions

    @Test
    void theInstructionIsTheFirstParagraphUnderTheHeading() {
        bold("Exercise 1-The Story");
        text(FULL_LINE);
        near(plain("questions about them."));
        text("The story of Anna and Maria.");
        text("1. One");

        assertThat(instructions()).containsExactly(FULL_LINE + " questions about them.");
    }

    @Test
    void theTextAfterAColonIsTheStartOfTheInstruction() {
        bold("Exercise 1: " + FULL_LINE);
        near(inBold("questions, please."));
        text("1. One");

        assertThat(instructions()).containsExactly(FULL_LINE + " questions, please.");
    }

    @Test
    void whenNothingFollowsTheColonTheInstructionStartsOnTheNextLine() {
        bold("Exercise 1:");
        text("Answer the questions.");
        text("1. One");

        assertThat(instructions()).containsExactly("Answer the questions.");
    }

    @Test
    void theInstructionComesAfterTheTitleOnTheLineUnderTheNumber() {
        bold("Exercise 1");
        bold("The Story");
        text("Answer the questions.");
        text("1. One");

        assertThat(headings()).containsExactly("1 | The Story");
        assertThat(instructions()).containsExactly("Answer the questions.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1. One", "A. One", "a) one"})
    void theFirstItemIsNotAPartOfTheInstructionEvenWithNoSpaceBeforeIt(String item) {
        bold("Exercise 1-The Story");
        text(FULL_LINE);
        near(plain("questions about them."));
        near(plain(item));

        assertThat(instructions()).containsExactly(FULL_LINE + " questions about them.");
    }

    @Test
    void anExerciseThatStartsWithItsItemsHasNoInstruction() {
        bold("Exercise 1-The Story");
        text("1. One");
        text("2. Two");

        assertThat(instructions()).containsExactly("");
    }

    @Test
    void anExerciseOfAHeadingAloneHasNoInstruction() {
        text("A line of the text before.");
        bold("Exercise 1-The Story");

        assertThat(instructions()).containsExactly("");
    }

    @ParameterizedTest
    @CsvSource({"-4, true", "-3.9, false"})
    void linesThatStandNearAreOneParagraphEvenWhenTheFirstIsShort(float further, boolean goesOn) {
        text(FULL_LINE);
        bold("Exercise 1-The Story");
        text("Read the story.");
        down(further);
        text("Answer the questions.");
        text("1. One");

        assertThat(instructions())
                .containsExactly(goesOn ? "Read the story. Answer the questions." : "Read the story.");
    }

    @ParameterizedTest
    @CsvSource({"-8.5, true", "-8.4, false"})
    void aSmallSpaceBetweenParagraphsIsSeenWhenTheLinesOfTheTextStandCloser(float further, boolean goesOn) {
        text(FULL_LINE);
        down(-10);
        text("questions about them.");
        bold("Exercise 1-The Story");
        text("Read the story.");
        down(further);
        text("Answer the questions.");
        text("1. One");

        assertThat(instructions())
                .containsExactly(goesOn ? "Read the story. Answer the questions." : "Read the story.");
    }

    @Test
    void aLineThatStandsFarGoesOnWhenTheSentenceHadNoRoomToEnd() {
        bold("Exercise 1-The Story");
        text(FULL_LINE);
        text("questions of the exercise.");
        text("The story of Anna and Maria.");
        text("1. One");

        assertThat(instructions()).containsExactly(FULL_LINE + " questions of the exercise.");
    }

    @Test
    void aLineThatStandsFarIsAParagraphOfItsOwnAfterALineWithRoom() {
        text(FULL_LINE);
        bold("Exercise 1-The Story");
        text("Answer the questions");
        text("who is Anna and who is Maria");
        text("1. One");

        assertThat(instructions()).containsExactly("Answer the questions");
    }

    @ParameterizedTest
    @ValueSource(strings = {".", "?", "!", ":", "\u2026", ".\u201d", ".)", ".\")"})
    void aLineThatStandsFarIsAParagraphOfItsOwnAfterTheEndOfASentence(String end) {
        bold("Exercise 1-The Story");
        text(FULL_SENTENCE + end);
        text("Example. Who is Anna?");
        text("1. One");

        assertThat(instructions()).containsExactly(FULL_SENTENCE + end);
    }

    @ParameterizedTest
    @ValueSource(strings = {",", ")", "\u201d"})
    void aCommaAndAClosingSignAloneDoNotEndASentence(String sign) {
        bold("Exercise 1-The Story");
        text(FULL_SENTENCE + sign);
        text("then answer.");
        text("1. One");

        assertThat(instructions()).containsExactly(FULL_SENTENCE + sign + " then answer.");
    }

    @Test
    void aLineOfAClosingSignAloneIsReadToo() {
        bold("Exercise 1-The Story");
        text(")");
        text("Answer the questions.");

        assertThat(instructions()).containsExactly(")");
    }

    @ParameterizedTest
    @CsvSource({"2, true", "2.1, false"})
    void inATextSetWideTheNextSentenceMayStartOnTheNextLine(float further, boolean goesOn) {
        text(FULL_LINE);
        text("questions about them.");
        // A note that is set closer does not decide for the text.
        text(FULL_LINE);
        near(plain("questions of the note."));
        text(FULL_LINE);
        text("questions about them.");
        bold("Exercise 1-The Story");
        text(FULL_SENTENCE + ".");
        down(further);
        text("Then answer.");
        text("1. One");

        assertThat(instructions()).containsExactly(FULL_SENTENCE + "." + (goesOn ? " Then answer." : ""));
    }

    @Test
    void howWideATextIsSetIsNotJudgedByLinesInDifferentFonts() {
        text(FULL_LINE);
        text("questions about them.");
        for (int title = 1; title < 4; title++) {
            bold(FULL_LINE);
            near(plain("friends of Anna."));
        }
        bold("Exercise 1-The Story");
        text(FULL_SENTENCE + ".");
        text("Then answer.");
        text("1. One");

        assertThat(instructions()).containsExactly(FULL_SENTENCE + ". Then answer.");
    }

    @Test
    void aBoldSentenceUnderAFullTitleIsTheInstruction() {
        text("A line of the text before.");
        bold("Exercise 1-The Story about Two Friends Who Went to the Town");
        near(inBold("Read the story and answer."));
        text("1. One");

        assertThat(headings()).containsExactly("1 | The Story about Two Friends Who Went to the Town");
        assertThat(instructions()).containsExactly("Read the story and answer.");
    }

    @Test
    void aBoldLineUnderAShortTitleIsNotAPartOfTheTitle() {
        text(FULL_LINE);
        bold("Exercise 1-The Story");
        near(inBold("Read and answer"));
        text("1. One");

        assertThat(headings()).containsExactly("1 | The Story");
        assertThat(instructions()).containsExactly("Read and answer");
    }

    @Test
    void aHyphenAfterANumberKeepsTheSpace() {
        bold("Exercise 1-The Story");
        text("Give an 8-");
        near(plain("to 10-minute talk."));

        assertThat(instructions()).containsExactly("Give an 8- to 10-minute talk.");
    }

    @Test
    void theEdgeOfThePageIsThatOfItsMainTextAndNotOfARunningLine() {
        add(EDGE, sized(FULL_LINE + " " + FULL_LINE, TEXT - 0.5f));
        text(FULL_LINE);
        bold("Exercise 1-The Story");
        text(FULL_LINE);
        text("questions of the exercise.");
        down(10);
        text("1. One");

        assertThat(instructions()).containsExactly(FULL_LINE + " questions of the exercise.");
    }

    @Test
    void theStepIsMeasuredInSizesOfTheFont() {
        text(FULL_LINE);
        near(plain("questions about them."));
        bold("Exercise 1-The Story");
        add(EDGE, sized("Read the", 15), plain("story."));
        down(-3);
        add(EDGE, sized("Answer the", 15), plain("questions."));
        text("1. One");

        assertThat(instructions()).containsExactly("Read the story. Answer the questions.");
    }

    @Test
    void theFirstLineOfAParagraphMayBeIndented() {
        bold("Exercise 1-The Story");
        add(EDGE + 18, plain("Read the story."));
        near(plain("Answer the questions."));
        near(plain("Ask a friend."));
        near(EDGE - 12, plain("A note on the margin."));

        assertThat(instructions()).containsExactly("Read the story. Answer the questions. Ask a friend.");
    }

    @Test
    void aLabelOfTheHeadingMayBeLargerThanTheTextAfterIt() {
        add(EDGE, inBold("Exercise 1:", 13), plain(FULL_LINE));
        near(plain("questions about them."));
        text("1. One");

        assertThat(instructions()).containsExactly(FULL_LINE + " questions about them.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-", "\u2010"})
    void aWordDividedByAHyphenGoesOnWithoutASpaceAndADashKeepsIt(String hyphen) {
        bold("Exercise 1-The Story");
        text("Take the quiz at example.org/Global" + hyphen);
        near(plain("Quiz and write the answers -"));
        near(plain("all of them."));

        assertThat(instructions())
                .containsExactly(
                        "Take the quiz at example.org/Global" + hyphen + "Quiz and write the answers - all of them.");
    }

    @Test
    void aBoldLineOnTheNextPageIsNotAPartOfTheTitle() {
        text("A line of the text before.");
        bold("Exercise 1-The Story about Two Friends Who Went to the Town");
        newPage();
        bold("Read and answer.");
        text("1. One");

        assertThat(headings()).containsExactly("1 | The Story about Two Friends Who Went to the Town");
        assertThat(instructions()).containsExactly("Read and answer.");
    }

    @Test
    void aDashAloneOnItsLineIsNotAHyphenOfAWord() {
        text(FULL_LINE);
        bold("Exercise 1-The Story");
        text("-");
        near(plain("answer the questions."));

        assertThat(instructions()).containsExactly("- answer the questions.");
    }

    @Test
    void anEmptyColonInALargerFontLeavesTheWholeInstructionToTheNextLines() {
        add(EDGE, sized("Exercise 1:", 14));
        add(EDGE, sized("Answer the questions.", 14));
        text("1. One");
        text("2. Two");
        text("3. Three");

        assertThat(instructions()).containsExactly("Answer the questions.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"5. Then write about it.", "B. Then write about it."})
    void aLineThatStartsWithALaterNumberOrLetterMayBeTheEndOfTheInstruction(String line) {
        bold("Exercise 1-The Story");
        text(FULL_LINE);
        near(plain(line));
        text("1. One");

        assertThat(instructions()).containsExactly(FULL_LINE + " " + line);
    }

    @Test
    void everyPageHasItsOwnEdge() {
        text(FULL_LINE + " questions about them.");
        newPage();
        bold("Exercise 1-The Story");
        text(FULL_LINE);
        text("questions of the exercise.");
        text("1. One");

        assertThat(instructions()).containsExactly(FULL_LINE + " questions of the exercise.");
    }

    @Test
    void aLineInAnotherFontOnTheNextPageIsNotAPartOfTheParagraph() {
        bold("Exercise 1-The Story");
        text(FULL_LINE);
        newPage();
        bold("teacher school lesson");
        text("1. One");

        assertThat(instructions()).containsExactly(FULL_LINE);
    }

    @Test
    void aSmallerLineIsNotAPartOfTheParagraph() {
        bold("Exercise 1-The Story");
        text(FULL_LINE);
        near(sized("A note of the author.", TEXT - 1));
        text("1. One");

        assertThat(instructions()).containsExactly(FULL_LINE);
    }

    @Test
    void theFirstItemRightAfterTheColonIsNotAnInstruction() {
        bold("Exercise 1: 1. Who is Anna?");
        near(inBold("Where does she live?"));
        text("2. Who is Maria?");

        assertThat(instructions()).containsExactly("");
    }

    @Test
    void aBoldTitleOfTheSizeOfTheTextMayTakeTwoLines() {
        text(FULL_LINE);
        bold("Exercise 1-The Story about Two Friends Who Went to the Town");
        down(-4);
        bold("by Train");
        text("Answer the questions.");
        text("1. One");

        assertThat(headings()).containsExactly("1 | The Story about Two Friends Who Went to the Town by Train");
        assertThat(instructions()).containsExactly("Answer the questions.");
    }

    @Test
    void aLineInAnotherFontIsNotAPartOfTheParagraph() {
        bold("Exercise 1-The Story");
        text(FULL_LINE);
        near(plain("questions about them."));
        near(inBold("teacher school lesson"));
        bold("Exercise 2-The Words");
        text(FULL_LINE);
        near(plain("questions about them."));
        near(sized("teacher school lesson", TEXT + 0.5f));

        assertThat(instructions())
                .containsExactly(FULL_LINE + " questions about them.", FULL_LINE + " questions about them.");
    }

    @ParameterizedTest
    @CsvSource({"11, true", "12, false", "36, false"})
    void theLinesOfAParagraphStartAtTheSameEdge(float further, boolean goesOn) {
        bold("Exercise 1-The Story");
        text(FULL_LINE);
        near(EDGE + further, plain("questions about them."));

        assertThat(instructions()).containsExactly(goesOn ? FULL_LINE + " questions about them." : FULL_LINE);
    }

    @Test
    void aLineThatStandsHigherIsNotAPartOfTheParagraph() {
        bold("Exercise 1-The Story");
        text(FULL_LINE);
        near(plain("questions about them."));
        down(-20);
        text("a second column");

        assertThat(instructions()).containsExactly(FULL_LINE + " questions about them.");
    }

    @Test
    void aParagraphGoesOnToTheNextPageWhenItsLastLineIsFull() {
        bold("Exercise 1-The Story");
        text(FULL_LINE);
        newPage();
        add(EDGE + 36, plain("questions about them."));
        text("The story of Anna and Maria.");

        assertThat(instructions()).containsExactly(FULL_LINE + " questions about them.");
    }

    @ParameterizedTest
    @CsvSource({"175.5, false", "176, true"})
    void aParagraphEndsWithThePageWhenItsLastLineHasRoomForTheNextWord(float gap, boolean goesOn) {
        text(FULL_LINE);
        bold("Exercise 1-The Story");
        // The longest line ends at 350 points, and "story" with the space before it takes 27.5 of them.
        add(EDGE, plain("Answer"), plain("questions").after(gap));
        newPage();
        text("story by story.");

        assertThat(instructions()).containsExactly(goesOn ? "Answer questions story by story." : "Answer questions");
    }

    // The time and the pages without text

    @Test
    void theTimeIsAskedForAgainAndAgainAndTheParsingStopsWhenItIsOver() {
        text("A line of the text before.");
        bold("Exercise 1-The Story");
        text("1. One");
        newPage();
        bold("Exercise 2-The Words");
        text("1. Two");
        PdfDocument document = document();
        // Every page and its lines are read, the lines are looked at as headings, and each of two exercises asks twice.
        // The result asks too.
        int questions = 2 + 5 + 5 + 2 * 2 + 1;

        for (int answers = 0; answers < questions; answers++) {
            AtomicInteger left = new AtomicInteger(answers);
            assertThatThrownBy(() -> ExerciseBlocks.of(
                            document, List.of(MARKING), List.of(), List.of(), () -> left.getAndDecrement() > 0))
                    .as("the time is over after %d questions", answers)
                    .isInstanceOf(ParsingTimeExceededException.class)
                    .hasMessage("The time for parsing the document is over");
        }
        AtomicInteger enough = new AtomicInteger(questions);
        assertThat(ExerciseBlocks.of(
                                document, List.of(MARKING), List.of(), List.of(), () -> enough.getAndDecrement() > 0)
                        .exercises())
                .hasSize(2);
    }

    @Test
    void thePagesWithoutTextAreNamedByTheirNumbers() {
        text("A line of the text.");
        newPage();
        newPage();
        lines.add(new PdfLine(List.of()));
        newPage();
        text("Another line of the text.");

        DocumentStructure structure = ExerciseBlocks.of(document(), List.of(MARKING), List.of(), List.of(), () -> true);

        assertThat(structure.pagesWithoutText()).containsExactly(2, 3);
    }

    private List<String> headings() {
        return headings(MARKING);
    }

    private List<String> headings(ExerciseMarking marking) {
        return exercises(marking).stream()
                .map(exercise -> exercise.number() + " | " + exercise.title())
                .toList();
    }

    private List<String> instructions() {
        return exercises().stream()
                .map(exercise -> exercise.body().instruction())
                .toList();
    }

    /** The first and the last line of every exercise. */
    private List<String> spans() {
        return exercises().stream()
                .map(exercise ->
                        textOf(exercise).getFirst() + " .. " + textOf(exercise).getLast())
                .toList();
    }

    private static List<String> textOf(ExerciseBlock exercise) {
        return exercise.lines().stream().map(line -> line.line().text()).toList();
    }

    private static ExerciseMarking marking(After after) {
        return new ExerciseMarking(List.of("Exercise"), true, true, Set.of(after));
    }
}
