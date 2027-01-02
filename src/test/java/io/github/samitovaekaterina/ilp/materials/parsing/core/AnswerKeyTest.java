package io.github.samitovaekaterina.ilp.materials.parsing.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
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
    void anAnswerWithoutATextIsNotAnAnswer() {
        exercise("1", "The Story", 3);
        key();
        text("Exercise 1");
        text("1. red");
        text("2.");
        text("blue");

        assertThat(answers()).containsExactly("1: 1. red");
        assertThat(only().key().unread()).containsExactly("2.", "blue");
        assertThat(only().itemsWithoutAnAnswer()).containsExactly(2, 3);
    }

    @Test
    void aKeyOfANumberAloneHoldsNoAnswers() {
        bold("Exercise 1");
        text("1. Fill in the blank ___.");
        key();
        text("Exercise 1");
        text("1.");
        text("blue");

        assertThat(answers()).containsExactly("1:");
        assertThat(only().key().kind()).isEqualTo(AnswerKind.NO_KEY);
        assertThat(only().itemsWithoutAnAnswer()).containsExactly(1);
    }

    // The forms of a key are put together from all the signs, spaces and lines that books use.
    @Test
    void noWordOfAKeyIsLostHoweverTheKeyIsWritten() {
        String words = "red dog / blue cat / green";
        for (String name : List.of("/", ":/", ": ", ":", " ", " - ", "-Title/", ", page 3: ", " (page 3):")) {
            for (String sign : List.of(".", ")", ".)")) {
                for (String gap : List.of(" ", "", "/")) {
                    for (String join : List.of(" ", "/", "; ", " - ")) {
                        String[] answers = words.split(" / ");
                        StringBuilder key = new StringBuilder("Exercise 1" + name);
                        for (int answer = 0; answer < answers.length; answer++) {
                            key.append(answer == 0 ? "" : join)
                                    .append(answer + 1)
                                    .append(sign);
                            key.append(gap).append(answers[answer]);
                        }
                        assertThat(wordsReadIn(key.toString()))
                                .as(key.toString())
                                .contains("red", "dog", "blue", "cat", "green");
                    }
                }
            }
        }
    }

    private List<String> wordsReadIn(String key) {
        lines = new ArrayList<>();
        exercise("1", "The Story", 3);
        key();
        List.of(key.split("/")).forEach(line -> text(line.strip()));
        KeyPart part = only().key();
        String all = part.title() + " " + textOf(part) + " " + String.join(" ", part.unread());
        return List.of(all.split("[^a-z]+"));
    }

    // A pair that only some of the longest orders hold is not sure
    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "2 1 3; 3:, 1:, 3:, 2:, 1:, 2:",
                "2 1; 3:, 1:, 3:, 2: 1. a, 1: 1. b, 2:",
                "1 3; 3:, 1: 1. a, 3: 1. b, 2:, 1:, 2:"
            })
    void ofSeveralLongestOrdersOnlyThePairsOfAllOfThemAreTaken(String parts, String expected) {
        for (String number : List.of("3", "1", "3", "2", "1", "2")) {
            bold("Exercise " + number);
            text("1. Who?");
        }
        key();
        char answer = 'a';
        for (String number : parts.split(" ")) {
            part(number, "", String.valueOf(answer++));
        }

        assertThat(answers()).containsExactly(expected.split(", "));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1 2 3", "1 3 2", "2 1 3", "2 3 1", "3 1 2", "3 2 1"})
    void aPartWithOneExerciseForItIsTakenInAnyOrder(String order) {
        List<String> numbers = List.of("1", "2", "3");
        List<String> texts = List.of("am", "is", "are");
        numbers.forEach(number -> exercise(number, "", 1));
        numbers.forEach(number -> exercise("7", "T" + number, 1));
        key();
        for (String number : order.split(" ")) {
            part(number, "", texts.get(numbers.indexOf(number)));
        }
        for (String number : order.split(" ")) {
            part("7", "T" + number, texts.get(numbers.indexOf(number)));
        }

        assertThat(answers()).containsExactly("1: 1. am", "2: 1. is", "3: 1. are", "7: 1. am", "7: 1. is", "7: 1. are");
    }

    @Test
    void anExerciseWithoutATitleDoesNotTakeOneOfTwoPartsWithItsNumber() {
        bold("Exercise 1");
        text("1. Who?");
        key();
        part("1", "The Story", "a");
        part("1", "The Words", "b");
        part("2", "", "c");

        assertThat(answers()).containsExactly("1:");
    }

    @Test
    void exercisesOfDifferentNamesMayBeAnsweredInAnotherOrder() {
        exercise("1", "The Story", 1);
        exercise("1", "The Words", 1);
        key();
        part("1", "The Words", "a");
        part("1", "The Story", "b");

        assertThat(answers()).containsExactly("1: 1. b", "1: 1. a");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "exercise 2 / 1. fly",
                "exercise 2: / 1. fly",
                "exercise 2 1. fly",
                "exercise 2: 1. fly",
                "exercise 2 - The Words / 1. fly",
                "exercise 2: The Words / 1. fly",
                "exercise 2 (page 3): 1. fly",
                "exercise 2 (page 3):1.fly",
                "exercise 2 (page 3) 1. fly",
                "exercise 2, page 3 1. fly",
                "exercise 2, page 3, 1. fly",
                "exercise 2, p. 3, 1. fly",
                "exercise 2:1. fly"
            })
    void aNameWithASmallLetterAfterAFullLineStartsAPartWhenTheNumbersStartAgain(String name) {
        exercise("1", "The Story", 2);
        exercise("2", "The Words", 1);
        key();
        text("Exercise 1");
        text("1. go");
        text("2. " + FULL_LINE);
        linesOf(name).forEach(this::text);

        assertThat(answers()).containsExactly("1: 1. go, 2. " + FULL_LINE, "2: 1. fly");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "1. - 2. green 3. red; 3. red; 1. - 2. green",
                "1) - 2) green 3) red; 3. red; 1) - 2) green",
                "1. \u2013 2. green 3. red; 3. red; 1. \u2013 2. green",
                "1. \u2014 5. green 6. red; 6. red; 1. \u2014 5. green",
                "1. a - 2. green 3. red; 1. a -, 2. green, 3. red; ''",
                "1. - / 2. green / 3. red; 1. -, 2. green, 3. red; ''",
                "1. a / - 2. green 3. red; 1. a, 2. green, 3. red; -",
                "1.- 2. green 3. red; 3. red; 1.- 2. green",
                "1)\u2013 2) green 3) red; 3. red; 1)\u2013 2) green",
                "1. \u2212 2. green 3. red; 3. red; 1. \u2212 2. green",
                "1.go - 2.went - 3.gone; 1. go -, 2. went -, 3. gone; ''",
                "1.a - 2.b 3.c; 1. a -, 2. b, 3. c; ''",
                "1. the 2. \u2013 3. a 4. \u2013; 1. the, 4. \u2013; 2. \u2013 3. a",
                "1. / - 2. green 3. red; 2. green, 3. red; 1. / -",
                "1 - 2. green 3. red; 3. red; 1 - 2. green",
                "1- 2. green 3. red; 3. red; 1- 2. green",
                "1 - / 2. green 3. red; 2. green, 3. red; 1 -",
                "1. 5 - 2. 4 3. 6; 1. 5 -, 2. 4, 3. 6; ''",
                "1. 2 - 2. 4 3. 6; 1. 2 -, 2. 4, 3. 6; ''",
                "1. 1 - 2. 4 3. 6; 1. 1 -, 2. 4, 3. 6; ''",
                "1. 1 - 2. 2 - 3. 3; 1. 1 -, 2. 2 -, 3. 3; ''",
                "1. 5 - 2. 1 - 3. 6; 1. 5 -, 2. 1 -, 3. 6; ''",
                "1. I was 1 - 2. She was 3 - 3. We were 6; 1. I was 1 -, 2. She was 3 -, 3. We were 6; ''",
                "1. red 2 - 3. green 4. blue; 4. blue; 1. red 2 - 3. green",
                "1 - 2. green 3 - 4. red 5. blue; 5. blue; 1 - 2. green 3 - 4. red"
            })
    void aRangeMayHaveSpacesAroundItsDash(String lines, String answers, String unread) {
        exercise("1", "The Story", 3);
        key();
        text("Exercise 1");
        linesOf(lines).forEach(this::text);

        assertThat(answers()).containsExactly("1: " + answers);
        assertThat(only().key().unread()).containsExactlyElementsOf(linesOf(unread));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "1.-2. run; 1.-2. run",
                "1. 2. 3. a b c; 1. 2. / 3. a b c",
                "1.; 1.",
                "1-3. run; 1-3. run",
                "1 - 2 run; 1 - 2 run",
                "1 \u2013 2 run; 1 \u2013 2 run",
                "See pages 3 - 5 of the book; ''",
                "(1) red (2) blue; (1) red (2) blue",
                "(1 - 2) run; (1 - 2) run",
                "1 - a; ''",
                "a. go b. come; a. go b. come",
                "15; ''",
                "15 pages; ''",
                "2nd book; ''",
                "Unit 1 / 1-3. run; Unit 1 1-3. run",
                "Answers will vary.; ''",
                "See page 3.; ''",
                "Notes on page 3, line 2; ''"
            })
    void unreadAnswersUnderNoNameAreKeptAndANoteIsNot(String line, String unread) {
        exercise("1", "The Story", 1);
        key();
        linesOf(line).forEach(this::text);

        assertThat(structure().answersWithoutAnExercise())
                .flatExtracting(KeyPart::unread)
                .containsExactlyElementsOf(linesOf(unread));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "Exercise 1:1.a 2.b; 1. a, 2. b",
                "Exercise 1 (page 3):1.a 2.b; 1. a, 2. b",
                "Exercise 1:1. blue; 1. blue",
                "Exercise 1, page 3:1. blue 2. red; 1. blue, 2. red"
            })
    void anAnswerMayStandRightAfterTheColon(String line, String answers) {
        exercise("1", "The Story", 2);
        key();
        text(line);

        assertThat(answers()).containsExactly("1: " + answers);
        assertThat(only().key().answers().getFirst().lines().getFirst().line().text())
                .startsWith("1.");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "1. am / 2.are.; 1. am, 2. are.; ''",
                "1. am / 2)are); 1. am, 2. are); ''",
                "1. am 2.) are; 1. am, 2. are; ''",
                "1). am 2). are; 1. am, 2. are; ''",
                "1). 2). / red blue; ''; 1). / 2). / red blue",
                "1. blue 2. red 2.green.; 1. blue; 2. red 2.green."
            })
    void aNumberWithItsAnswerIsNotANumberAlone(String lines, String answers, String unread) {
        exercise("1", "The Story", 2);
        key();
        text("Exercise 1");
        linesOf(lines).forEach(this::text);

        assertThat(answers()).containsExactly(("1: " + answers).strip());
        assertThat(only().key().unread()).containsExactlyElementsOf(linesOf(unread));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "exercise 2, page 1.",
                "exercise 2 (page 1).",
                "exercise 2, part 1. It was hard.",
                "exercise 2 a.",
                "exercise 2 times: 1. a"
            })
    void aSentenceOfAnAnswerMayGoOnWithTheNameOfAnExerciseAndAnotherNumber(String line) {
        exercise("1", "The Story", 2);
        exercise("2", "The Words", 1);
        key();
        text("Exercise 1");
        text("1. go");
        text("2. " + FULL_LINE);
        text(line);
        text("Exercise 2");
        text("1. fly");

        assertThat(answers()).last().isEqualTo("2: 1. fly");
        assertThat(others()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                // A number of several parts goes to its last digit.
                "Exercise 1.12 / 1. a; 1.12 on 1: 1. a; ''",
                // A sign before the next number is not a paragraph of its own.
                "Exercise 7 / 1. a / * 2. b / * 3. c / Good luck!; 7 on 1: 1. a, 2. b, 3. c; * / * / Good luck!",
                "Exercise 7 1 - 3. red; 7 on 1: ; 1 - 3. red",
                "Exercise 7 / 5. -3; 7 on 1: 5. -3; ''",
                "Exercise 7 / 5. -9; 7 on 1: ; 5. -9",
                "Exercise 7 / 5. -5; 7 on 1: 5. -5; ''",
                "Exercise 7, page 3 1. am; 7 on 1: 1. am; ''",
                "Exercise 7 - 5: 1. am / 2. is; 7 on 1: 2. is; 5: 1. am",
                "Exercise 7 blue; 7 on 1: ; blue",
                "Exercise 7 1. a: b 2. c; 7 on 1: 1. a: b, 2. c; ''",
                "Exercise 7: The Story: 1. a; 7 on 1: 1. a; The Story:",
                "Exercise 7 / 1. a 2- 3. b; 7 on 1: ; 1. a 2- 3. b",
                "Exercise 7 / 3. -3 c; 7 on 1: 3. -3 c; ''",
                "Exercise 7. / 1. a; 7 on 1: 1. a; ''",
                "Exercise 7) 1. a; 7 on 1: 1. a; ''",
                "Exercise 7. (page 3) 1. a; 7 on 1: 1. a; ''",
                "Exercise 7. (page 3), 1. a; 7 on 1: 1. a; ''",
                "Exercise 7. (1) red (2) blue; 7 on 1: ; 1) red (2) blue",
                "Exercise 7 'red'; 7 on 1: ; '''red'''",
                "Exercise 7 - 1-3. red; 7 on 1: ; 1-3. red",
                "Exercise 7 - (1) red; 7 on 1: ; (1) red",
                "Exercise 7 - Verbs 2.; 7 on 1: ; ''"
            })
    void everyPartOfTheKeyIsReadByTheSameRules(String lines, String answers, String unread) {
        exercise("1", "The Story", 1);
        key();
        linesOf(lines).forEach(this::text);

        assertThat(others()).extracting(String::strip).containsExactly(answers.strip());
        assertThat(structure().answersWithoutAnExercise().getFirst().unread())
                .containsExactlyElementsOf(linesOf(unread));
    }

    @Test
    void anAnswerMayBeSetSmallerThanItsNumber() {
        exercise("1", "The Story", 1);
        key();
        text("Exercise 1");
        add(EDGE, sized("1.", 12), sized("a long answer", TEXT));
        add(EDGE, sized("1999", 7));

        assertThat(answers()).containsExactly("1: 1. a long answer");
    }

    @Test
    void theTitleOfTheAnswersIsNotAPartOfThem() {
        exercise("1", "The Story", 1);
        bold("2.11: Answer Key");
        text("Exercise 1");
        text("1. am");

        assertThat(answers()).containsExactly("1: 1. am");
        assertThat(others()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Unit 3. Answer Key",
                "Unit 1. Answer Key",
                "1. Answer Key",
                "Answer Key for Unit 1.",
                "Answer Key for Unit 1. Present Simple",
                "Answer Key for Units 1-3 and 4",
                "Answer Key 2.1",
                "Answer Key 1-3",
                "Answer Key (1.2)",
                "Answer Key - A. Present Simple"
            })
    void theNumberOfAUnitInTheTitleOfTheAnswersIsNotThatOfAnAnswer(String title) {
        exercise("1", "The Story", 1);
        add(EDGE, inBold(title, 14));
        text("Exercise 1");
        text("1. am");

        assertThat(answers()).containsExactly("1: 1. am");
        assertThat(others()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "Answer Key 1. am 2. is; 1. am, 2. is",
                "Answer Key 5. so 6. be; 5. so, 6. be",
                "Answer Key 1.am; 1. am",
                "Answer Key:1.am; 1. am",
                "Answer Key:1. am; 1. am",
                "Answer Key:1.am 2.is; 1. am, 2. is",
                "Answer Key: 1. I am.; 1. I am.",
                "Answer Key: 1. I am. 2. You are.; 1. I am., 2. You are.",
                "1. Answer Key: 2. is; 2. is",
                "1. Answer Key: 1. am; 1. am",
                "Answer Key for Unit 3: 1. am; 1. am",
                "Answer Key for Unit 3 1. am 2. is; 1. am, 2. is",
                "Answer Key (Unit 3) 1. am; 1. am"
            })
    void theAnswersMayFollowTheirTitleOnItsLine(String title, String answers) {
        for (float size : new float[] {TEXT, TEXT + 4}) {
            exercise("1", "The Story", 1);
            add(EDGE, inBold(title, size));
            add(EDGE, inBold("The next unit", TEXT + 4));
        }

        assertThat(others()).containsExactly(" on 1: " + answers, " on 1: " + answers);
        assertThat(structure().answersWithoutAnExercise())
                .allSatisfy(part -> assertThat(part.unread()).isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
        "Exercise 7. The Story, The Story",
        "'Exercise 7, page 3', page 3",
        "Exercise 7) The Story, The Story",
        "Exercise 7.(page 3) The Story, The Story",
        "'Exercise 7 (page 3), The Story', The Story",
        "Exercise 7., ''"
    })
    void theSignAfterTheNumberIsNotAPartOfTheTitle(String name, String title) {
        exercise("1", "The Story", 1);
        key();
        text(name);
        text("1. a");

        assertThat(structure().answersWithoutAnExercise())
                .extracting(KeyPart::title)
                .containsExactly(title);
    }

    @Test
    void lettersOnTheLineOfTheTitleAreKeptToo() {
        exercise("1", "The Story", 1);
        add(EDGE, inBold("Answer Key: a. blue b. red", 14));
        add(EDGE, inBold("Answer Key - a. go b. come", 14));
        add(EDGE, inBold("Answer Key: A. cook B. doctor", 14));

        assertThat(structure().answersWithoutAnExercise())
                .flatExtracting(KeyPart::unread)
                .containsExactly("a. blue b. red", "a. go b. come", "A. cook B. doctor");
    }

    @Test
    void theLinesUnderALargerTitleWithAnAnswerAreNotNotes() {
        exercise("1", "The Story", 1);
        add(EDGE, sized("Answer Key 1. " + FULL_LINE, 14));
        text("and the rest of it");
        text("2. is");

        assertThat(others()).containsExactly(" on 1: 1. " + FULL_LINE + " and the rest of it, 2. is");
    }

    @Test
    void aNameWithADotIsNotATitleOfThePart() {
        exercise("1", "The Story", 1);
        exercise("1", "The Words", 1);
        key();
        text("Exercise 1.");
        text("1. a");
        text("Exercise 1.");
        text("1. b");

        assertThat(answers()).containsExactly("1: 1. a", "1: 1. b");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Exercise 1*",
                "Exercise 1;",
                "Exercise 1]",
                "Exercise 1 (page 3)*",
                "Exercise 1. \u2014",
                "Exercise 1 - *"
            })
    void aSignAfterTheNumberIsNotATitleOfThePart(String name) {
        exercise("1", "The Story", 1);
        exercise("1", "The Words", 1);
        key();
        text(name);
        text("1. a");
        text(name);
        text("1. b");

        assertThat(answers()).containsExactly("1: 1. a", "1: 1. b");
    }

    @Test
    void theSignOfANoteIsNotTheSizeOfTheAnswers() {
        exercise("1", "The Story", 3);
        key();
        text("Exercise 1");
        add(EDGE, plain("1. red"), sized("1", 6));
        text("2. blue");
        add(EDGE, sized("* Or green.", 8));
        text("3. c");

        assertThat(answers()).containsExactly("1: 1. red 1, 2. blue, 3. c");
        assertThat(only().key().unread()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "true; 10; Answer Key; 3. fly / 4. go; 1. travel, 2. goes, 3. fly, 4. go",
                "true; 10; Answer Key 58; 3. fly; 1. travel, 2. goes, 3. fly",
                "true; 10; ANSWER KEY (continued); 3. fly; 1. travel, 2. goes, 3. fly",
                "true; 10; Answer Key; to the sea / 3. fly; 1. travel, 2. goes to the sea, 3. fly",
                "true; 10; Answer Key; 1. fly; 1. travel, 2. goes",
                "true; 10; Answer Key; a. fly; 1. travel, 2. goes",
                "true; 10; Answer Key; 1-2. fly; 1. travel, 2. goes",
                "true; 10; Answer Key 1. a; 3. fly; 1. travel, 2. goes",
                "true; 14; Answer Key; 3. fly; 1. travel, 2. goes",
                "false; 10; Answer Key; 3. fly; 1. travel, 2. goes, 3. fly",
                "false; 10; Answer Key; 1. fly; 1. travel, 2. goes",
                "false; 14; Answer Key; 3. fly; 1. travel, 2. goes"
            })
    void aTitleOfAnswersInTheMiddleOfAPartDoesNotEndIt(
            boolean onTheNextPage, float size, String title, String after, String answers) {
        exercise("1", "The Story", 4);
        key();
        text("Exercise 1");
        text("1. travel");
        add(EDGE + 200, plain("2. goes"));
        if (onTheNextPage) {
            newPage();
        }
        add(EDGE, inBold(title, size));
        linesOf(after).forEach(this::text);

        assertThat(answers()).containsExactly("1: " + answers);
        assertThat(only().key().unread()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "3. be / 4. is; 3. be, 4. is",
                "2. be / 3. is; 2. be, 3. is",
            })
    void aLargerTitleOfAnswersEndsThePart(String lines, String answers) {
        exercise("1", "The Story", 4);
        key();
        text("Exercise 1");
        text("1. travel");
        text("2. goes");
        add(EDGE, inBold("Answer Key for Unit 2", 14));
        linesOf(lines).forEach(this::text);

        assertThat(answers()).containsExactly("1: 1. travel, 2. goes");
        assertThat(others()).containsExactly(" on 1: " + answers);
    }

    @Test
    void theNumberOfAnExerciseMayHaveManyParts() {
        exercise("1", "The Story", 1);
        key();
        text("Exercise 1" + ".1".repeat(20_000));
        text("1. a");

        assertThat(others()).containsExactly("1" + ".1".repeat(20_000) + " on 1: 1. a");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/red/ or /blue/", "$5 a day", "+ go", "* red", "___ red", "[a] red", "\u201cred\u201d"})
    void aSignThatStartsTheTextAfterTheNameIsKept(String text) {
        exercise("1", "The Story", 1);
        key();
        text("Exercise 1. " + text);

        assertThat(only().key().unread()).containsExactly(text);
    }

    @Test
    void theSecondAnswerGoesOnAfterATitleToo() {
        exercise("1", "The Story", 2);
        key();
        text("Exercise 1");
        text("1. travel");
        bold("Answer Key");
        text("2. goes");

        assertThat(answers()).containsExactly("1: 1. travel, 2. goes");
    }

    @Test
    void lettersOnTheLineOfTheTitleAreNotATitleOfThePart() {
        exercise("1", "The Story", 1);
        add(EDGE, inBold("Answer Key: a. go b. come", 14));
        text("1. x");

        assertThat(structure().answersWithoutAnExercise())
                .flatExtracting(KeyPart::unread)
                .containsExactly("a. go b. come");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1. am", "Exercise 1: 1. am"})
    void aNoteUnderTheOnlyAnswerIsNotAPartOfIt(String line) {
        exercise("1", "The Story", 1);
        key();
        text(line);
        add(EDGE, sized("* a note", 8));

        assertThat(Stream.concat(answers().stream(), others().stream())).anyMatch(part -> part.endsWith(": 1. am"));
    }

    @Test
    void theNumberOfTheFirstAnswerMayBeLargerThanItsText() {
        exercise("1", "The Story", 2);
        key();
        text("Exercise 1");
        add(EDGE, sized("1.", 12), plain(FULL_LINE));
        text("and the rest of it");
        text("2. is");

        assertThat(answers()).containsExactly("1: 1. " + FULL_LINE + " and the rest of it, 2. is");
    }

    @Test
    void aTitleOfAnswersMayStandBetweenANameAndItsAnswers() {
        exercise("1", "The Story", 1);
        key();
        text("Exercise 1");
        newPage();
        bold("Answer Key");
        text("1. run");

        assertThat(answers()).containsExactly("1: 1. run");
        assertThat(others()).isEmpty();
    }

    @Test
    void aLineOfWordsUnderATitleInsideTheAnswersIsKept() {
        exercise("1", "The Story", 2);
        key();
        text("Exercise 1");
        text("1. travel");
        text("2. goes");
        bold("Answer Key");
        text("Some words");

        assertThat(answers()).containsExactly("1: 1. travel, 2. goes");
        assertThat(only().key().unread()).containsExactly("Some words");
    }

    @Test
    void aNoteUnderTheTitleOfTheAnswersIsNotAnAnswer() {
        exercise("1", "The Story", 1);
        key();
        text("5. blue");
        add(EDGE, sized("* Or green.", 8));
        text("6. c");

        assertThat(others()).containsExactly(" on 1: 5. blue, 6. c");
    }

    @Test
    void theSizeOfTheAnswersIsThatOfTheirTextAndOfTheirPage() {
        exercise("1", "The Story", 2);
        text("A line of the text.");
        text("One more line of the text.");
        key();
        text("Exercise 1");
        // The answers of this page are set smaller than its text, and the note is still smaller.
        add(EDGE, sized("1. red", 8));
        add(EDGE, sized("* See page 3.", 6));
        add(EDGE, sized("2.", 10), sized("blue", 8));
        newPage();
        bold("Answer Key for Unit 2");
        add(EDGE, sized("1. one", 12));
        add(EDGE, sized("* See page 9.", 10));
        add(EDGE, sized("2. two", 12));
        add(EDGE, sized("3. three", 12));

        assertThat(answers()).containsExactly("1: 1. red, 2. blue");
        assertThat(others()).containsExactly(" on 2: 1. one, 2. two, 3. three");
    }

    @Test
    void aLargerLineInsideTheAnswersEndsThePart() {
        exercise("1", "The Story", 2);
        key();
        text("Exercise 1");
        text("1. travel");
        add(EDGE, inBold("1.1. Words", 14));
        text("2. goes");

        assertThat(answers()).containsExactly("1: 1. travel");
        assertThat(others()).containsExactly(" on 1: 2. goes");
    }

    @ParameterizedTest
    @ValueSource(floats = {10, 14})
    void aTitleOfAnswersInsideThemIsNotAWordOfTheAnswerBefore(float size) {
        exercise("1", "The Story", 2);
        exercise("2", "The Words", 1);
        key();
        text("Exercise 1");
        text("1. travel");
        text("2. goes");
        add(EDGE, inBold("Answer Key", size));
        text("Exercise 2");
        text("1. fly");

        assertThat(answers()).containsExactly("1: 1. travel, 2. goes", "2: 1. fly");
        assertThat(exercises())
                .allSatisfy(exercise -> assertThat(exercise.key().unread()).isEmpty());
        assertThat(others()).isEmpty();
    }

    @Test
    void aBoldFirstItemIsNotTheTitleThatTheKeyLacks() {
        bold("Exercise 1");
        bold("1. Fill ___");
        text("2. Word ___");
        bold("Exercise 1 - Work");
        text("1. example");
        key();
        part("1", "Real", "blue");
        part("1", "Work", "green");

        assertThat(structure().exercises()).extracting(ExerciseBlock::title).containsExactly("", "Work");
        assertThat(answers()).containsExactly("1: 1. blue", "1: 1. green");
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

    @ParameterizedTest
    @ValueSource(strings = {"see 2. b", "see 2.b", "see 2)b"})
    void theFirstLineOfAnswersIsNotATitleWhenItHoldsANumber(String line) {
        exercise("1", "The Story", 1);
        key();
        text("Exercise 1: " + line);
        text("1. a");

        assertThat(only().key().title()).isEmpty();
        assertThat(answers()).containsExactly("1: 1. a");
        assertThat(only().key().unread()).containsExactly(line);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "Exercise 1, page 3, 1. Time: noon 2. green; 1. Time: noon, 2. green",
                "Exercise 1, p. 3, 1. Time: noon 2. green; 1. Time: noon, 2. green",
                "Exercise 1, page 3, 1. The time is 9:30 2. green; 1. The time is 9:30, 2. green",
                "Exercise 1, page 3, 1. 2025 2. green; 1. 2025, 2. green",
                "Exercise 1 Verbs 1. Time: noon 2. green; 1. Time: noon, 2. green",
                "Exercise 1 Verbs 1) Time: noon 2) green; 1. Time: noon, 2. green",
                "Exercise 1 Verbs 1.Time: noon 2.green; 1. Time: noon, 2. green",
                "Exercise 1, page 1. Verbs: / 1. am / 2. is; 1. am, 2. is",
                "Exercise 1, Unit 2. Verbs: 1. 7 2. 9; 1. 7, 2. 9",
                "Exercise 1, Unit 1. Verbs: 1. 7 2. 9; 1. 7, 2. 9",
                "Exercise 1, page 3. Answers: am, is; ''",
                "Exercise 1, page 1. Answers: 2. are; 2. are",
                "Exercise 1, Unit 1. Verbs: 2. are; 2. are",
                "Exercise 1, Unit 1. Section 2. Verbs: / 1. am / 2. are; 1. am, 2. are",
                "Exercise 1, Unit 1. Section 2. Verbs: 1. am 2. are; 1. am, 2. are",
                "Exercise 1, pages 1, 2. Answers: / 1. am / 2. are; 1. am, 2. are",
                "Exercise 1, pages 1, 2. Answers: 1. am / 2. are; 1. am, 2. are",
                "Exercise 1, pages 2, 3. Answers: 1. am 2. are; 1. am, 2. are"
            })
    void aColonOrANumberInsideAnAnswerIsNotItsStart(String line, String answers) {
        exercise("1", "The Story", 2);
        key();
        linesOf(line).forEach(this::text);

        assertThat(answers()).containsExactly(answers.isEmpty() ? "1:" : "1: " + answers);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "Exercise 1, page 1. Answers: 2. are; 2. are; page 1. Answers:",
                "Exercise 1, Unit 1. Section 2. Verbs: / 1. am / 2. are; 1. am, 2. are; Unit 1. Section 2. Verbs:",
                "Exercise 1, pages 1, 2. Answers: 1. am / 2. are; 1. am, 2. are; ''",
                "Exercise 1, Unit 1. Verbs / 1. am / 2. are; 1. am, 2. are; Unit 1. Verbs",
                "Exercise 1, Unit 1. Section 2. / 1. am / 2. are; 1. am, 2. are; Unit 1. Section 2.",
                "Exercise 1, Unit 1. Section 2. / 2. are; 2. are; Unit 1. Section 2.",
                "Exercise 1, page 3. 1. am / 2. are; 1. am, 2. are; ''",
                "Exercise 1, pages 2, 3. 1. Time: noon / 2. are; 1. Time: noon, 2. are; ''",
                "Exercise 1 Verbs 1. 7 2. 9; 1. 7, 2. 9; ''",
                "Exercise 1 Verbs 1. So: 2. go; 2. go; Verbs 1. So:",
                "Exercise 1, Unit 2. Verbs: 1. am 2. is; 1. am, 2. is; ''",
                "Exercise 1 Verbs 1. I am 5. / 2. is; 1. I am 5., 2. is; Verbs",
                "Exercise 1 Verbs 1. went 2. I am 5. / 3. is; 1. went, 2. I am 5., 3. is; ''",
                "Exercise 1 Verbs 1. am / 3. is; 3. is; Verbs 1. am",
                "Exercise 1, page 3, 1. am / 1. so; 1. am; 1. so",
                "Exercise 1 Verbs 1. (a) 2. is; 1. (a), 2. is; ''",
                "Exercise 1, Unit 1. Verbs 1. am 2. is; 1. am, 2. is; Unit 1. Verbs",
                "Exercise 1 Verbs 1. went 2. go / 1. red 2. blue; 1. went, 2. go; 1. red 2. blue",
                "Exercise 1, Unit 2. Verbs / 2. are; 2. are; Unit 2. Verbs",
                "Exercise 1, pages 2, 3. Verbs / 1. am / 2. are; 1. am, 2. are; pages 2, 3. Verbs",
                "Exercise 1, Unit 1.2. Verbs / 1. am / 2. are; 1. am, 2. are; Unit 1.2. Verbs",
                "Exercise 1, page 3, 1. am 2. are / 1. so; 1. am, 2. are; 1. so",
                "Exercise 1 Verbs 1. am / 2. are; 1. am, 2. are; Verbs",
                "Exercise 1 Verbs 2. are; 2. are; Verbs",
                "Exercise 1, page 3, 2. are / 3. is; 2. are, 3. is; page 3,",
                "Exercise 1, p. 3, 2. are / 3. is; 2. are, 3. is; p. 3,",
                "Exercise 1, Unit 3, 2. are / 3. is; 2. are, 3. is; Unit 3,",
                "Exercise 1 Verbs 2. are / 3. is; 3. is; Verbs 2. are",
                "Exercise 1, Unit 2. verbs / 3. is; 3. is; Unit 2. verbs",
                "Exercise 1, Unit 2. Verbs / 3. is; 3. is; Unit 2. Verbs",
                "Exercise 1 Verbs 1. am 2. Time: noon; 1. am, 2. Time: noon; ''"
            })
    void theNumbersInANameAreNotThoseOfItsAnswers(String line, String answers, String unread) {
        exercise("1", "The Story", 2);
        key();
        linesOf(line).forEach(this::text);

        assertThat(answers()).containsExactly("1: " + answers);
        assertThat(only().itemsWithoutAnAnswer())
                .hasSize((answers.contains("1. ") ? 0 : 1) + (answers.contains("2. ") ? 0 : 1));
        assertThat(String.join(" ", only().key().unread())).isEqualTo(unread);
    }

    @Test
    void theWordsAfterAPageWithoutASignAreATitle() {
        exercise("1", "The Story", 1);
        key();
        text("Exercise 1, page 3, Verbs");
        text("1. am");

        assertThat(only().key().title()).isEqualTo("page 3, Verbs");
    }

    @Test
    void ofThreeExercisesAndTwoPartsWithOneNumberNoneIsSure() {
        List.of("1", "1", "1").forEach(number -> exercise(number, "", 1));
        key();
        part("1", "", "am");
        part("1", "", "is");

        assertThat(answers()).containsExactly("1:", "1:", "1:");
    }

    @Test
    void aPartOfNoExerciseAfterTwoPartsWithOneNumberLeavesThemToTheirExercises() {
        List.of("1", "1").forEach(number -> exercise(number, "", 1));
        key();
        part("1", "", "am");
        part("1", "", "is");
        part("2", "", "are");

        assertThat(answers()).containsExactly("1: 1. am", "1: 1. is");
    }

    @Test
    void thePageInANameIsNotATitleOfThePart() {
        exercise("1", "Verbs", 1);
        exercise("1", "Nouns", 1);
        key();
        part("1, page 3. Verbs", "", "am");
        part("1, page 4. Nouns", "", "is");

        assertThat(answers()).containsExactly("1: 1. am", "1: 1. is");
    }

    @Test
    void aLetterAfterANumberInATitleIsNotAnAnswer() {
        exercise("1", "Test 1.A", 1);
        exercise("1", "Test 1.B", 1);
        key();
        text("Exercise 1: Test 1.B");
        text("1. am");

        assertThat(answers()).containsExactly("1:", "1: 1. am");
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
                WORDS_OF_ANSWERS,
                WORDS_OF_A_REFERENCE,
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
