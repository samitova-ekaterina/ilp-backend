package io.github.samitovaekaterina.ilp.materials.parsing.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.materials.pdf.PdfColour;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfFilledRectangle;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfRect;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AnswerKindsTest extends DocumentOfLines {

    private static final PdfColour YELLOW = new PdfColour(255, 255, 0);

    @BeforeEach
    void theDocumentStartsWithAnExercise() {
        bold("Exercise 1-The Story");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "1. Who? / a. Anna / b. Maria; b; OPTION_LABEL",
                "1. Who? / a. Anna / b. Maria; B. Maria; OPTION_LABEL",
                "1. Who? / a. Anna / b. Maria; a, b; OPTION_LABEL",
                "1. Who? / a. Anna / b. Maria; a) Anna; OPTION_LABEL",
                "1. Who? / a. Anna / b. Maria; c; SENTENCE_PER_ITEM",
                "1. Who? / a. Anna / b. Maria; a cook; SENTENCE_PER_ITEM",
                "1. Who ___ it? / a. is / b. was; is; WORD_PER_GAP",
                "a. Anna / b. Maria / 1. a cook; b; OPTION_LABEL",
                "a. Anna / b. Anna / 1. a cook; b; OPTION_LABEL",
                "a. Anna / b. Maria / 1. a cook; a cook = anna; PAIRS",
                "a. Anna / b. Maria / 1. a cook; = anna; PAIRS",
                "a. Anna / b. Maria / 1. a cook; a cook = Dan; SENTENCE_PER_ITEM",
                "a. Anna / b. Maria / 1. a cook; Anna; SENTENCE_PER_ITEM",
                "1. Anna ___ a cook.; is; WORD_PER_GAP",
                "1. Anna is a good cook.; a cook; MARKED_FRAGMENTS",
                "1. Anna is a good cook.; GOOD; MARKED_FRAGMENTS",
                "1. Anna is a good cook.; cook good; SENTENCE_PER_ITEM",
                "1. Anna is a good cook.; a bad cook; SENTENCE_PER_ITEM",
                "1. Is she a cook or a doctor?; a; SENTENCE_PER_ITEM",
                "1. Is she a cook or a doctor?; a doctor; SENTENCE_PER_ITEM",
                "1. Is she a cook or a doctor?; a cook; MARKED_FRAGMENTS",
                "1. Anna is a good cook.; ...; SENTENCE_PER_ITEM",
                "1. Anna is a cook.; Anna is a cook. She is good.; SENTENCE_PER_ITEM"
            })
    void theKindOfAnAnswerIsToldByTheAnswerAndItsItem(String lines, String answer, AnswerKind kind) {
        for (String line : lines.split(" / ")) {
            text(line);
        }
        key();
        text("1. " + answer);

        assertThat(only().key().kind()).isEqualTo(kind);
    }

    @Test
    void theKindIsThatOfMostOfTheAnswers() {
        text("1. Anna ___ a cook.");
        text("2. Maria ___ a cook.");
        text("3. Dan is a cook.");
        key();
        text("1. is");
        text("2. is");
        text("3. Yes");

        assertThat(only().key().kind()).isEqualTo(AnswerKind.WORD_PER_GAP);
    }

    @Test
    void ofTwoKindsInEqualNumbersNoneIsTaken() {
        text("1. Anna ___ a cook.");
        text("2. Dan is a cook.");
        key();
        text("1. is");
        text("2. Yes");

        assertThat(only().key().kind()).isEqualTo(AnswerKind.UNKNOWN);
    }

    @Test
    void withoutAnswersToItsItemsAnExerciseHasNoKey() {
        text("1. Anna ___ a cook.");
        assertThat(only().key().kind()).isEqualTo(AnswerKind.NO_KEY);

        key();
        text("2. is");
        assertThat(only().key().answers()).hasSize(1);
        assertThat(only().key().kind()).isEqualTo(AnswerKind.NO_KEY);
    }

    @ParameterizedTest
    @CsvSource({
        "255, 255, 0, FRAGMENT_AND_CORRECTION",
        "150, 211, 211, FRAGMENT_AND_CORRECTION",
        "150, 210, 210, SENTENCE_PER_ITEM",
        "0, 61, 0, FRAGMENT_AND_CORRECTION",
        "255, 255, 255, SENTENCE_PER_ITEM",
        "0, 0, 0, SENTENCE_PER_ITEM"
    })
    void aRepeatedItemWithAColouredMarkAndMoreWordsIsAFragmentWithItsCorrection(
            int red, int green, int blue, AnswerKind kind) {
        text("1. She insisted in driving.");
        key();
        text("1. She insisted in driving. on");
        mark(new PdfColour(red, green, blue));

        assertThat(only().key().kind()).isEqualTo(kind);
    }

    @Test
    void aMarkOfAPatternOrBesideTheAnswerDoesNotCount() {
        text("1. She insisted in driving.");
        key();
        text("1. She insisted in driving. on");
        mark(null);
        filled.add(new PdfFilledRectangle(new PdfRect(EDGE, 0, 200, 20), YELLOW));

        assertThat(only().key().kind()).isEqualTo(AnswerKind.SENTENCE_PER_ITEM);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "She insisted in driving.; MARKED_FRAGMENTS",
                "She insisted on driving. on; SENTENCE_PER_ITEM",
                "She insisted in drivings on; SENTENCE_PER_ITEM"
            })
    void aMarkedAnswerThatIsNotTheItemWithMoreWordsIsOfAnotherKind(String answer, AnswerKind kind) {
        text("1. She insisted in driving.");
        key();
        text("1. " + answer);
        mark(YELLOW);

        assertThat(only().key().kind()).isEqualTo(kind);
    }

    @ParameterizedTest
    @CsvSource({"4, 4, FRAGMENT_AND_CORRECTION", "7, 4, SENTENCE_PER_ITEM", "4, 7, SENTENCE_PER_ITEM"})
    void aWordIsMarkedWhenItsMiddleIs(float toTheRight, float down, AnswerKind kind) {
        text("1. She insisted in driving.");
        key();
        text("1. She insisted in driving. on");
        PdfRect word = lines.getLast().words().getLast().place();
        filled.add(new PdfFilledRectangle(new PdfRect(word.left() + toTheRight, word.top() + down, 2, 2), YELLOW));

        assertThat(only().key().kind()).isEqualTo(kind);
    }

    @Test
    void theMarksAreThoseOfThePageOfTheAnswer() {
        text("1. She insisted in driving.");
        add(EDGE, inBold("Answer Key", TEXT + 4));
        newPage();
        text("Exercise 1");
        text("1. She insisted in driving. on");
        PdfRect place = placeOfTheLastLine();
        newPage();
        filled.add(new PdfFilledRectangle(place, YELLOW));

        assertThat(only().key().kind()).isEqualTo(AnswerKind.SENTENCE_PER_ITEM);
    }

    // The signs of a doubtful end

    @Test
    void anExerciseIsCutOffWhenTheNumbersStartAgainAfterTheBoldLineThatEndedIt() {
        text("1. Who?");
        text("2. Why?");
        bold("Part B");
        text("Answer the questions.");
        text("1. When?");

        assertThat(only().isCutOff()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
        "Part B, 3. When?, false",
        "Part B, No number, false",
        "1.2 Part B, 1. When?, false",
        "Answer Key, 1. When?, false",
        "Exercise 2-The End, 1. When?, false"
    })
    void anotherEndIsNotACutOffExercise(String line, String after, boolean isCutOff) {
        text("1. Who?");
        bold(line);
        text(after);

        assertThat(only().isCutOff()).isEqualTo(isCutOff);
    }

    @Test
    void aSureEndAfterTheBoldLineStopsTheSearchForNumbers() {
        text("1. Who?");
        bold("Part B");
        text("A text.");
        bold("Exercise 2-The End");
        text("1. When?");
        assertThat(exercises()).extracting(ExerciseBlock::isCutOff).containsExactly(false, false);

        bold("Part C");
        add(EDGE, inBold("Chapter 2", TEXT + 4));
        text("1. When?");
        assertThat(exercises()).extracting(ExerciseBlock::isCutOff).containsExactly(false, false);

        newPage();
        bold("Exercise 3-More");
        bold("Part D");
        text("1. When?");
        bold("Part E");
        key();
        text("1. Then");
        assertThat(exercises()).extracting(ExerciseBlock::isCutOff).containsExactly(false, false, false);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "1. Who? / 2. Why? / so; true",
                "1. Who? / and / 2. Why? / so; false",
                "1. Who? / and / 2. Why?; false",
                "1. Who? / 2. Why? / a. yes / b. no; true",
                "1. Who? / so; false",
                "no items; false"
            })
    void theTailIsLongWhenTheLastItemTakesMoreLinesThanAnyOther(String lines, boolean isLong) {
        for (String line : lines.split(" / ")) {
            text(line);
        }

        assertThat(only().body().hasALongTail()).isEqualTo(isLong);
    }

    // The time

    // The time of the processor does not depend on what else the computer does.
    @Test
    void aLongAnswerIsNotComparedWithEveryWordOfALongItem() {
        text("1. " + "a ".repeat(100_000));
        key();
        text("1. " + "a ".repeat(100_000));
        ThreadMXBean thread = ManagementFactory.getThreadMXBean();
        long before = thread.getCurrentThreadCpuTime();
        assertThat(before).as("the time of the processor is counted").isPositive();

        assertThat(only().key().kind()).isEqualTo(AnswerKind.MARKED_FRAGMENTS);
        // A comparison of every two words takes about half a minute, and one look at each word a part of a second.
        assertThat(Duration.ofNanos(thread.getCurrentThreadCpuTime() - before)).isLessThan(Duration.ofSeconds(8));
    }

    @Test
    void theTimeIsAskedForWhileTheAnswersAreCompared() {
        text("1. She is a cook.");
        key();
        text("1. a cook");
        int questions = questionsOf();

        text("2. She is a cook.");
        assertThat(questionsOf()).isGreaterThan(questions);
        assertThatThrownBy(() -> new AnswerKinds(document(), () -> false).kindOf(only().body(), only().key()))
                .isInstanceOf(ParsingTimeExceededException.class);
    }

    @Test
    void theTimeIsAskedForEachSectionOfAnswersAndForEachWordLookedAtForAMark() {
        text("1. She is a cook.");
        add(EDGE, inBold("Chapter 2", TEXT + 4));
        int questions = questionsOf();
        lines.removeLast();
        add(EDGE, inBold("Answer Key", TEXT + 4));
        assertThat(questionsOf()).isEqualTo(questions + 1);

        text("Exercise 1");
        text("1. She is a cook. on");
        ExerciseBlock exercise = only();
        AtomicInteger asked = new AtomicInteger();
        new AnswerKinds(document(), () -> asked.incrementAndGet() > 0).kindOf(exercise.body(), exercise.key());
        // The answer, each of its six words, and each of the four words of the item.
        assertThat(asked).hasValue(1 + 6 + 4);
    }

    private int questionsOf() {
        int[] asked = new int[1];
        ExerciseBlocks.of(document(), List.of(MARKING), List.of("Answer Key"), () -> {
            asked[0]++;
            return true;
        });
        return asked[0];
    }

    private void key() {
        add(EDGE, inBold("Answer Key", TEXT + 4));
        text("Exercise 1");
    }

    private void mark(PdfColour colour) {
        filled.add(new PdfFilledRectangle(placeOfTheLastLine(), colour));
    }

    private ExerciseBlock only() {
        return exercises().getFirst();
    }
}
