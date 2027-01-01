package io.github.samitovaekaterina.ilp.materials.parsing.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AnswerKeyTest extends DocumentOfLines {

    // The answers under the name of one exercise

    @Test
    void theAnswersStandUnderTheNameOfTheExerciseOneUnderAnother() {
        exercise("1", "The Story", 3);
        key();
        text("Exercise 1");
        text("1. a book");
        text("2) " + FULL_LINE);
        text("questions");
        text("3.a pen");

        assertThat(answers()).containsExactly("1: 1. a book, 2. " + FULL_LINE + " questions, 3. a pen");
        assertThat(structure().answersWithoutAnExercise()).isEmpty();
        assertThat(only().itemsWithoutAnAnswer()).isEmpty();
        assertThat(only().answersWithoutAnItem()).isEmpty();
        assertThat(only().key().page()).isEqualTo(1);
    }

    @Test
    void theAnswersMayGoOnInOneParagraphAfterTheColon() {
        exercise("1", "The Story", 4);
        key();
        text("EX 1, P 54 & 55: 1. a book 2. on");
        text("the wonderful table 3. a well-");
        text("known fountain pen, or not, 4.");
        text("red");

        assertThat(answers())
                .containsExactly(
                        "1: 1. a book, 2. on the wonderful table, 3. a well-known fountain pen, or not,, 4. red");
    }

    @Test
    void anAnswerKeepsTheLinesThatItsWordsStandOn() {
        exercise("1", "The Story", 2);
        key();
        text("EX 1: 1. a 2. on");
        newPage();
        text("the table");

        assertThat(only().key().answers().get(1).lines())
                .extracting(line -> line.page() + " " + line.line().text())
                .containsExactly("1 2. on", "2 the table");
    }

    @Test
    void anItemWithoutAnAnswerAndAnAnswerWithoutAnItemAreNamed() {
        exercise("1", "The Story", 3);
        key();
        text("Exercise 1");
        text("1. a book");
        text("3. a pen");
        text("5. a cup");

        assertThat(only().itemsWithoutAnAnswer()).containsExactly(2);
        assertThat(only().answersWithoutAnItem())
                .extracting(ExerciseAnswer::number)
                .containsExactly(5);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "1. a 2. b 4. d; 1. a, 4. d; 2. b",
                "1. a 2. b 3 c 4. d; 1. a, 4. d; 2. b 3 c",
                "1. a 2. b 2. c 3. d; 1. a, 3. d; 2. b 2. c",
                "1. a 2. He is 7. So 3. d; 1. a, 3. d; 2. He is 7. So",
                "b 2. c 3. d; 2. c, 3. d; b",
                "Various answers; ''; Various answers",
                "1-9 Who is 10. a; 10. a; 1-9 Who is",
                "1. a 2.-5 b; 1. a; 2.-5 b",
                "1. a 2. \u20135 b; 1. a; 2. \u20135 b",
                "1. a 2.\u20105 b; 1. a; 2.\u20105 b",
                "1. a 2.\u20145 b; 1. a; 2.\u20145 b",
                "1. a 2. b 3.; 1. a; 2. b 3.",
                "1. a 2. b 3 c; 1. a; 2. b 3 c",
                "1. a 2. b 4 c; 1. a, 2. b 4 c; ''",
                "1. a 2. 3. c; ''; 1. a 2. / 3. c",
                "1. 2. 3. a b c; ''; 1. 2. / 3. a b c",
                "1.a 2.b 3.c; 1. a, 2. b, 3. c; ''",
                "1. a 2. b B. 1. x 2. y 3. z; 1. a; 2. b B. / 1. x 2. y 3. z",
                "1. a * 2. b \u2026 3. c; 1. a *, 2. b \u2026, 3. c; ''"
            })
    void inAParagraphAnAnswerThatCannotBeToldFromTheNextIsUnread(String line, String answers, String unread) {
        exercise("1", "The Story", 2);
        key();
        text("EX 1: " + line);

        assertThat(answers()).containsExactly(answers.isEmpty() ? "1:" : "1: " + answers);
        assertThat(only().key().unread()).containsExactlyElementsOf(linesOf(unread));
    }

    private static List<String> linesOf(String lines) {
        return lines.isEmpty() ? List.of() : List.of(lines.split(" / "));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "1. a / 2. He is 1. So / 3. d; 1. a; 2. He is / 1. So 3. d",
                "1. a / 2. He is 2. So / 3. d; 1. a, 3. d; 2. He is 2. So",
                "1. a / 2. He is 9. So / 3. d; 1. a, 3. d; 2. He is 9. So",
                "1. a / 2. b / 4. d; 1. a, 2. b, 4. d; ''",
                "1. a / 2. b 3 c / 4. d; 1. a, 4. d; 2. b 3 c",
                "1. a / 2. b 4 c / 4. d; 1. a, 2. b 4 c, 4. d; ''",
                "1. a / 2. b 2 c / 4. d; 1. a, 2. b 2 c, 4. d; ''",
                "1. a / 2. b / 2. c / 3. d; 1. a, 3. d; 2. b / 2. c",
                "1. a / 2. b / Task 2 / 1. c / 2. d; 1. a, 2. b; Task 2 / 1. c 2. d",
                "1. a / 2. b / 3. c / Good luck!; 1. a, 2. b, 3. c; Good luck!",
                "1. a / b / 3. c / 4. d; 3. c, 4. d; 1. a / b",
                "1. a / 2. b / 2. c / 4. d; 1. a, 4. d; 2. b / 2. c",
                "1. a / 3. b / 2. c / 5. d; 2. c, 5. d; 1. a / 3. b",
                "1. a / 2. b / OR c / 3. d; 1. a, 3. d; 2. b / OR c",
                "1. a / so / 2. b / so / 3. c; 1. a so, 2. b so, 3. c; ''",
                "1. a / so / 2. b; 2. b; 1. a / so",
                "1. a / so / 2. b / so / 3. c / 4. d; 3. c, 4. d; 1. a / so / 2. b / so",
                "1. a / * / 2. b / 3. c; 2. b, 3. c; 1. a / *",
                "1. a / * 2. b / 3. c; 1. a, 2. b, 3. c; *",
                "a note / 1. a / 2. b; 1. a, 2. b; a note",
                "1. a 2. b / 3. c; 1. a, 2. b, 3. c; ''"
            })
    void oneUnderAnotherANumberInsideALineMayBeAWord(String lines, String answers, String unread) {
        exercise("1", "The Story", 2);
        key();
        text("Exercise 1");
        for (String line : lines.split(" / ")) {
            text(line);
        }

        assertThat(answers()).containsExactly("1: " + answers);
        assertThat(only().key().unread()).containsExactlyElementsOf(linesOf(unread));
    }

    @Test
    void aLostNumberMayLeaveItsAnswerInTheTwoLinesOfTheOneBefore() {
        exercise("1", "The Story", 2);
        key();
        text("Exercise 1");
        text("1. " + FULL_LINE);
        text("questions");
        text("3. c");
        text("4. d");

        assertThat(answers()).containsExactly("1: 3. c, 4. d");
        assertThat(only().key().unread()).containsExactly("1. " + FULL_LINE + " questions");
    }

    @ParameterizedTest
    @CsvSource({"0.5, small, small", "0.6, small, ''", "0.6, 2. small, 2. small"})
    void aLineSetSmallerThanTheFirstAnswerIsANoteUnlessItStartsWithANumber(float smaller, String line, String unread) {
        exercise("1", "The Story", 2);
        key();
        text("Exercise 1");
        add(EDGE, sized("Answers", TEXT - 2));
        text("1. a");
        add(EDGE, sized(line, TEXT - smaller));

        assertThat(answers()).containsExactly("1: 1. a");
        assertThat(only().key().unread()).containsExactlyElementsOf(linesOf(unread));
    }

    @Test
    void withoutANumberedLineTheFirstLineTellsWhatANoteIs() {
        exercise("1", "The Story", 2);
        key();
        text("Exercise 1");
        text("Various answers");
        add(EDGE, sized("Chapter 1. Dreams", TEXT - 2));

        assertThat(answers()).containsExactly("1:");
        assertThat(only().key().unread()).containsExactly("Various answers");
    }

    // The name of an exercise in the key

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Exercise 1: 1. a 2. b",
                "Exercise 1 1. a 2. b",
                "Exercise 1, 1. a 2. b",
                "EXERCISE (EX) 1, page (P) 16: 1. a 2. b",
                "6.2.4. Exercise 1: 1. a 2. b",
                "EX 1, P17: 1. a 2. b",
                "Exercise 1. 1. a 2. b",
                "Exercise 1 (page 3) 1. a 2. b",
                "Exercise 1, page 16 1. a 2. b",
                "Exercise 1 (3) 1. a 2. b",
                "Exercise 1 (see page 3): 1. a 2. b"
            })
    void theNameMayBeFollowedByAPageAndByTheAnswers(String line) {
        exercise("1", "The Story", 2);
        key();
        text(line);

        assertThat(answers()).containsExactly("1: 1. a, 2. b");
        assertThat(only().key().unread()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "Exercise 1 - 1. x 2. y; 1. x 2. y",
                "Exercise 1 -1. x 2. y; 1. x 2. y",
                "Exercise 1 \u2014 page 54: 1. x 2. y; page 54: 1. x 2. y",
                "Exercise 1 \u2014 (page 54) 1. x; (page 54) 1. x",
                "Exercise 1 - 1. Words; 1. Words",
                "Exercise 1 - 10 Words: a list; ''"
            })
    void aTitleWithANumberMayBeTheAnswersSoItIsUnreadToo(String line, String unread) {
        exercise("1", "The Story", 2);
        key();
        text(line);
        text("1. a");
        text("2. b");

        assertThat(answers()).containsExactly("1: 1. a, 2. b");
        assertThat(only().key().unread()).containsExactlyElementsOf(linesOf(unread));
    }

    @Test
    void theNumberOfAPageInBracketsIsNotThatOfAnAnswer() {
        exercise("1", "The Story", 3);
        key();
        text("Exercise 1 (page 3)");
        text("Answers will vary.");

        assertThat(answers()).containsExactly("1:");
        assertThat(only().key().unread()).containsExactly("Answers will vary.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.2", "1-2", "1\u20132", "1.2.3", "1\u20102", "1\u20112", "1\u20142"})
    void aNumberOfSeveralPartsIsNotThatOfItsFirstPart(String number) {
        exercise("1", "The Story", 1);
        key();
        part(number, "", "a");

        assertThat(only().key().isNone()).isTrue();
        assertThat(others()).containsExactly(number + " on 1: 1. a");
    }

    @Test
    void anAnswerMayHoldTheNameOfAnExercise() {
        exercise("1", "The Story", 1);
        exercise("2", "The Words", 3);
        key();
        text("Exercise 2");
        text("1. " + FULL_LINE);
        text("exercise 1 time a week.");
        text("2. Exercise 1 is easy.");
        text("3. c");
        text("exercise 1");
        text("1. a");

        assertThat(answers())
                .containsExactly(
                        "1: 1. a", "2: 1. " + FULL_LINE + " exercise 1 time a week., 2. Exercise 1 is easy., 3. c");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Exercise as in Exercise 1: 1. a",
                "See Exercise 1: 1. a",
                "Exercise: 1. a",
                "Exercises 1: 1. a",
                "Exercise one 1. a"
            })
    void anotherLineIsNotANameOfAnExercise(String line) {
        exercise("1", "The Story", 1);
        key();
        text(line);

        assertThat(only().key().isNone()).isTrue();
        assertThat(structure().answersWithoutAnExercise())
                .singleElement()
                .satisfies(part -> assertThat(part.number()).isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"Exercise, 1:", "Exercise 1., 1: 1. a"})
    void aNameMayEndItsLine(String name, String answers) {
        exercise("1", "The Story", 1);
        key();
        text(name);
        text("1. a");

        assertThat(answers()).containsExactly(answers);
    }

    @Test
    void theFirstLineOfAnswersIsNotATitleWhenItHoldsANumber() {
        exercise("1", "The Story", 1);
        key();
        text("Exercise 1: see 2. b");
        text("1. a");

        assertThat(only().key().title()).isEmpty();
        assertThat(answers()).containsExactly("1: 1. a");
        assertThat(only().key().unread()).containsExactly("see 2. b");
    }

    @Test
    void onAPageOfShortLinesTheLongestOneIsNotFull() {
        // The widest line ends twice as far to the right as the last answer.
        add(80, plain("a".repeat(20)));
        exercise("1", "The Story", 2);
        newPage();
        key();
        text("Exercise 1");
        text("1. a");
        text("2. b");
        text("Congratulations!");

        assertThat(answers()).containsExactly("1: 1. a, 2. b");
        assertThat(only().key().unread()).containsExactly("Congratulations!");
    }

    @Test
    void aTitleAfterTheNumberIsNotAnAnswer() {
        exercise("1", "The Story", 1);
        exercise("2", "The Words", 1);
        exercise("3", "The End", 1);
        key();
        text("Exercise 1-The 2. Story");
        text("1. a");
        text("Exercise 2: The Words");
        text("1. b");
        text("Exercise 3: The End");
        text("of it");

        assertThat(answers()).containsExactly("1: 1. a", "2: 1. b", "3:");
        assertThat(structure().exercises())
                .extracting(exercise -> exercise.key().title())
                .containsExactly("The 2. Story", "The Words", "");
        assertThat(structure().exercises().get(2).key().unread()).containsExactly("The End of it");
    }

    @Test
    void aLargerLineEndsTheAnswersOfAnExercise() {
        exercise("1", "The Story", 1);
        key();
        text("Exercise 1");
        text("1. a");
        add(EDGE, sized("1.1 Chapter 2", TEXT + 2));
        text("a note");

        assertThat(answers()).containsExactly("1: 1. a");
        assertThat(structure().answersWithoutAnExercise()).isEmpty();
    }

    @Test
    void theAnswersUnderNoNameAreGivenApart() {
        exercise("1", "The Story", 1);
        key();
        text("1. a");
        text("2. b");

        assertThat(only().key().isNone()).isTrue();
        assertThat(only().itemsWithoutAnAnswer()).containsExactly(1);
        assertThat(others()).containsExactly(" on 1: 1. a, 2. b");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1-%s", "1 - %s", "1\u2010%s", "1\u2011%s", "1\u2013%s", "1 \u2014 %s", "1A-%s"})
    void aHeadingAndItsNameInTheKeyAreReadAlike(String form) {
        bold("Exercise " + form.formatted("The Story"));
        text("1. Who?");
        key();
        text("Exercise " + form.formatted("The Story"));
        text("1. a");

        ExerciseBlock block = only();
        assertThat(block.title()).isEqualTo("The Story");
        assertThat(block.key().title()).isEqualTo(block.title());
        assertThat(block.key().number()).isEqualTo(block.number());
    }

    // Which part answers which exercise

    @Test
    void anExerciseIsFoundByItsNumberInAnyCase() {
        exercise("1a", "The Story", 1);
        exercise("2", "The Words", 1);
        key();
        part("1A", "Another Title", "a");
        part("3", "", "c");

        assertThat(answers()).containsExactly("1a: 1. a", "2:");
        assertThat(others()).containsExactly("3 on 1: 1. c");
    }

    @Test
    void theSameNumberInAnotherCaseIsTheSameNumber() {
        exercise("1a", "The Story", 1);
        exercise("1A", "The Words", 1);
        key();
        part("1a", "The Words", "a");

        assertThat(answers()).containsExactly("1a:", "1A: 1. a");
    }

    @Test
    void ofTheSameNumbersTheTitleTellsWhichIsWhich() {
        exercise("1", "The Story", 1);
        exercise("1", "The Words", 1);
        key();
        part("1", "The words!", "b");

        assertThat(answers()).containsExactly("1:", "1: 1. b");
    }

    @Test
    void ofTheSameNamesTheOrderTellsWhichIsWhich() {
        exercise("1", "The Story", 1);
        exercise("2", "Anna", 1);
        exercise("1", "The Story", 1);
        exercise("2", "Maria", 1);
        exercise("1", "The Story", 1);
        key();
        part("2", "Anna", "a");
        part("1", "The Story", "b");
        part("2", "Maria", "c");

        assertThat(answers()).containsExactly("1:", "2: 1. a", "1: 1. b", "2: 1. c", "1:");
    }

    @Test
    void whenTheOrderAllowsTwoPairsNoneIsTaken() {
        exercise("1", "The Story", 1);
        exercise("1", "The Story", 1);
        exercise("2", "Anna", 1);
        key();
        part("1", "The Story", "a");
        part("2", "Anna", "b");
        newPage();
        add(EDGE, inBold("Book 2", TEXT + 4));
        exercise("1", "The Words", 1);
        key();
        part("1", "", "c");
        part("1", "", "d");

        assertThat(answers()).containsExactly("1:", "1:", "2: 1. b", "1:");
        assertThat(others()).containsExactly("1 on 1: 1. a", "1 on 2: 1. c", "1 on 2: 1. d");
    }

    @Test
    void withoutATitleTheNumberAndTheOrderAreEnough() {
        bold("Exercise 1");
        text("1. Who?");
        exercise("2", "Anna", 1);
        bold("Exercise 1");
        text("1. Who?");
        key();
        part("1", "The Story", "a");
        part("2", "", "b");
        part("1", "", "c");

        assertThat(answers()).containsExactly("1: 1. a", "2: 1. b", "1: 1. c");
    }

    @Test
    void anAnswerSectionAnswersOnlyTheExercisesAfterTheSectionBefore() {
        exercise("1", "The Story", 1);
        key();
        part("1", "", "a");
        newPage();
        add(EDGE, inBold("Book 2", TEXT + 4));
        exercise("1", "The Words", 1);
        exercise("2", "The End", 1);
        key();
        part("1", "", "b");
        newPage();
        add(EDGE, inBold("Book 3", TEXT + 4));
        exercise("2", "No Key", 1);

        assertThat(answers()).containsExactly("1: 1. a", "1: 1. b", "2:", "2:");
    }

    @Test
    void aTitleOfAnswersInAListOfContentsLeavesTheExercisesToTheNextSection() {
        exercise("1", "The Story", 1);
        key();
        add(EDGE, inBold("The Words", TEXT + 4));
        exercise("2", "The Words", 1);
        key();
        part("1", "", "a");
        part("2", "", "b");

        assertThat(answers()).containsExactly("1: 1. a", "2: 1. b");
    }

    @Test
    void numberedLinesUnderATitleOfAnswersWithoutANameLeaveTheExercisesToo() {
        key();
        text("1. Chapter");
        add(EDGE, inBold("The Words", TEXT + 4));
        exercise("1", "The Story", 1);
        key();
        text("1. Chapter");
        add(EDGE, inBold("The End", TEXT + 4));
        exercise("2", "The Words", 1);
        key();
        part("1", "", "a");
        part("2", "", "b");

        assertThat(answers()).containsExactly("1: 1. a", "2: 1. b");
        assertThat(others()).containsExactly(" on 1: 1. Chapter", " on 1: 1. Chapter");
    }

    @Test
    void withTooManyPartsNothingIsMatched() {
        exercise("1", "The Story", 1);
        key();
        for (int part = 1; part <= 1000; part++) {
            text("Exercise " + part + ": 1. a");
        }
        assertThat(answers()).containsExactly("1: 1. a");

        text("Exercise 1001: 1. a");
        assertThat(answers()).containsExactly("1:");
        assertThat(structure().answersWithoutAnExercise()).hasSize(1001);
    }

    private void exercise(String number, String title, int items) {
        bold("Exercise " + number + "-" + title);
        for (int item = 1; item <= items; item++) {
            text(item + ". Who?");
        }
    }

    private void key() {
        add(EDGE, inBold("Answer Key", TEXT + 4));
    }

    private void part(String number, String title, String answer) {
        text("Exercise " + number + (title.isEmpty() ? "" : "-" + title));
        text("1. " + answer);
    }

    private DocumentStructure structure() {
        return ExerciseBlocks.of(
                document(),
                List.of(ExerciseMarking.wordWithNumber(List.of("Exercise", "EX"))),
                List.of("Answer Key"),
                () -> true);
    }

    private ExerciseBlock only() {
        return structure().exercises().getFirst();
    }

    private List<String> answers() {
        return structure().exercises().stream()
                .map(exercise -> (exercise.number() + ": " + textOf(exercise.key())).strip())
                .toList();
    }

    private List<String> others() {
        return structure().answersWithoutAnExercise().stream()
                .map(part -> part.number() + " on " + part.page() + ": " + textOf(part))
                .toList();
    }

    private static String textOf(KeyPart part) {
        return String.join(
                ", ",
                part.answers().stream()
                        .map(answer -> answer.number() + ". " + answer.text())
                        .toList());
    }
}
