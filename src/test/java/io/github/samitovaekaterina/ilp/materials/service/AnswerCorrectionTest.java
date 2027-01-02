package io.github.samitovaekaterina.ilp.materials.service;

import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.EXERCISE;
import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.NOW;
import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.OWNER;
import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.PLACED;
import static io.github.samitovaekaterina.ilp.materials.service.TestAuthorCheck.reasonOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.model.Flag;
import io.github.samitovaekaterina.ilp.materials.model.FlagStatus;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

class AnswerCorrectionTest {

    // The first gap has an answer of parsing, the second waits for one.
    private static final Map<String, Object> HALF_ANSWERED = body(part("g1", false, "boots"), part("g2", false));

    private final TestAuthorCheck check = new TestAuthorCheck(HALF_ANSWERED);

    @Test
    void anAnswerIsAddedInTheSpellingOfTheBankAndTheOtherPartsStay() {
        TaskRow task = correct(key("g2", "  SLIPPERS "));

        Map<String, Object> expected = body(part("g1", false, "boots"), part("g2", false, "slippers"));
        assertThat(task).isEqualTo(new TaskRow(2L, 1, "She wears ___ and ___.", expected, 5));
        assertThat(check.task.getBody()).isEqualTo(expected);
        assertThat(check.steps).containsExactly("number", "lock 1", "task", "time");
    }

    @Test
    void whatTheCorrectionDoesNotNameInAPartAndInTheBodyStays() {
        check.exerciseOf(
                "gap_bank",
                Map.of(
                        "note",
                        "kept",
                        "parts",
                        List.of(Map.of("id", "g1", "key", List.of("boots"), "isExample", false, "position", 7))));

        correct(key("g1", "scarf"));

        assertThat(check.task.getBody())
                .isEqualTo(Map.of(
                        "note",
                        "kept",
                        "parts",
                        List.of(Map.of("id", "g1", "key", List.of("scarf"), "isExample", false, "position", 7))));
    }

    @Test
    void aFlagOnTheChangedPartIsCorrectedAndKeepsTheEarlierAnswers() {
        check.exerciseOf("gap_bank", body(part("g1", false, "boots", "scarf"), part("g2", false, "slippers")));
        Flag onThePart = check.flagOnTask("multiple_answers", "g1", null);
        Flag onAnotherPart = check.flagOnTask("multiple_answers", "g2", null);
        Flag onTheExercise = check.flagOnExercise("text_in_image");

        correct(key("g1", "boots"));

        assertCorrected(onThePart, "boots/scarf");
        assertThat(check.readsForNewFlags).isEmpty();
        assertThat(onAnotherPart.getStatus()).isEqualTo(FlagStatus.PENDING);
        assertThat(onTheExercise.getStatus()).isEqualTo(FlagStatus.PENDING);
        assertThat(check.flags).hasSize(3);
    }

    // What parsing could not match stands in the flag already, and the author must go on seeing it.
    @Test
    void aValueThatParsingLeftInTheFlagIsNotWrittenOver() {
        check.exerciseOf("gap_bank", body(part("g1", false, "boots")));
        Flag flag = check.flagOnTask("multiple_answers", "g1", "bots");

        correct(key("g1", "scarf"));

        assertCorrected(flag, "bots");
    }

    @Test
    void theSecondCorrectionOfAPlaceWithoutAnEarlierAnswerDoesNotCallTheAnswerOfTheAuthorTheEarlierOne() {
        Flag flag = check.flagOnTask("key_not_matched", "g2", null);

        correct(key("g2", "slippers"));
        check.clock.advance(Duration.ofMinutes(1));
        correct(key("g2", "scarf"));

        assertCorrected(flag, null);
        assertThat(check.flags).containsExactly(flag);
    }

    @Test
    void aConfirmedPlaceCanStillBeCorrected() {
        Flag flag = check.flagOnTask("multiple_answers", "g1", null);
        flag.confirm(NOW.minusSeconds(60));

        correct(key("g1", "scarf"));

        assertCorrected(flag, "boots");
    }

    // Two gaps without an answer: with the first one filled the task is not ready yet.
    @Test
    void aFlagOnTheWholeTaskIsClosedOnlyWhenEveryPartHasAnAnswer() {
        check.exerciseOf("gap_bank", body(part("g1", false), part("g2", false)));
        Flag onTheTask = check.flagOnTask("key_not_matched", null, null);

        correct(key("g1", "boots"));
        assertThat(onTheTask.getStatus()).isEqualTo(FlagStatus.PENDING);

        correct(key("g2", "slippers"));
        assertCorrected(onTheTask, null);

        check.clock.advance(Duration.ofMinutes(1));
        correct(key("g2", "scarf"));
        assertThat(onTheTask.getClosedAt()).isEqualTo(NOW);
    }

    @Test
    void aCorrectionWithoutAFlagLeavesOneClosedFlagOfTheAuthorWithTheFirstAnswer() {
        correct(key("g1", "scarf"));
        correct(key("g1", "slippers"));

        assertThat(check.flags).hasSize(1);
        Flag flag = check.flags.getFirst();
        assertCorrected(flag, "boots");
        assertThat(flag.getTask()).isSameAs(check.task);
        assertThat(flag.getPlaceInTask()).isEqualTo("g1");
        assertThat(flag.getPlacedByUserId()).isEqualTo(OWNER);
        assertThat(flag.getPlacedAt()).isEqualTo(NOW);
        assertThat(reasonOf(flag)).isEqualTo("enter_manually");
        assertThat(RandomCodes.isPublicCode(flag.getPublicCode())).isTrue();
    }

    @Test
    void aFlagOnAnotherPartOrOnAllOfTheTaskDoesNotKeepTheEarlierAnswerOfThisOne() {
        Flag onAnotherPart = check.flagOnTask("key_not_matched", "g2", null);
        Flag onTheTask = check.flagOnTask("text_in_image", null, null);

        correct(key("g1", "scarf"));

        assertThat(check.flags).hasSize(3).startsWith(onAnotherPart, onTheTask);
        assertThat(check.flags.getLast().getPlaceInTask()).isEqualTo("g1");
        assertCorrected(check.flags.getLast(), "boots");
        assertThat(onAnotherPart.getStatus()).isEqualTo(FlagStatus.PENDING);
        assertThat(onTheTask.getStatus()).isEqualTo(FlagStatus.PENDING);
    }

    // No part was flagged. Without a trace the next correction would take "boots" for the document's.
    @Test
    void theFirstAnswerOfTheAuthorIsNeverKeptAsTheEarlierOne() {
        correct(key("g2", "slippers"));
        correct(key("g2", "scarf"));

        assertThat(check.flags).hasSize(1);
        assertCorrected(check.flags.getFirst(), null);
        assertThat(check.flags.getFirst().getPlaceInTask()).isEqualTo("g2");
    }

    @Test
    void onlyTheMarkOfAnExampleIsChangedAndTheEarlierAnswerIsKept() {
        correct(new PartCorrection("g1", null, true));

        assertThat(check.task.getBody()).isEqualTo(body(part("g1", true, "boots"), part("g2", false)));
        assertThat(check.flags).hasSize(1);
        assertCorrected(check.flags.getFirst(), "boots");
    }

    @Test
    void aCorrectionThatChangesNothingClosesNothing() {
        Flag flag = check.flagOnTask("multiple_answers", "g1", null);
        Flag waiting = check.flagOnTask("key_not_matched", "g2", null);

        correct(key("g1", "boots"), new PartCorrection("g2", null, false));
        correct(key("g1", "Boots"));

        assertThat(check.task.getBody()).isEqualTo(HALF_ANSWERED);
        assertThat(check.flags).containsExactly(flag, waiting);
        assertThat(check.flags).allMatch(one -> one.getStatus() == FlagStatus.PENDING);
        assertThat(check.steps).doesNotContain("time");
    }

    // The bank lacks it, but parsing gave it: only what the author adds is judged.
    @Test
    void anAnswerOfParsingThatIsNotInTheBankStaysBesideANewOne() {
        check.exerciseOf("gap_bank", body(part("g1", false, "a boot")));

        correct(key("g1", "a boot", "boots"));

        assertThat(check.task.getBody()).isEqualTo(body(part("g1", false, "a boot", "boots")));
    }

    @Test
    void aWordOutsideTheBankAndAnAnswerGivenTwiceAreRefusedTogetherWithAnUnknownPart() {
        assertThat(faults(key("g1", "boots", "BOOTS"), key("g2", "hat"), key("g9", "boots")))
                .containsExactly(
                        new Violation("parts[0].key", "duplicate"),
                        new Violation("parts[1].key", "not-in-bank"),
                        new Violation("parts[2].id", "unknown"));
        assertThat(faults(key("g1", "scarf", "scarf"))).containsExactly(new Violation("parts[0].key", "duplicate"));
        assertThat(faults(key("g1", "scarf", "Scarf"))).containsExactly(new Violation("parts[0].key", "duplicate"));
        assertThat(faults(key("g1", "hat", "hat")))
                .containsExactly(
                        new Violation("parts[0].key", "not-in-bank"), new Violation("parts[0].key", "duplicate"));
        // Nothing of a refused request is saved, not even its right part.
        assertThat(faults(key("g1", "scarf"), key("g2", "...")))
                .containsExactly(new Violation("parts[1].key", "not-in-bank"));
        assertThat(check.task.getBody()).isEqualTo(HALF_ANSWERED);
        assertThat(check.flags).isEmpty();
    }

    @Test
    void twoAnswersOfParsingThatDifferInFormAreNoFaultOfTheAuthor() {
        check.exerciseOf("gap_bank", body(part("g1", false, "boots", "Boots")));

        correct(key("g1", "boots", "Boots", "scarf"));

        assertThat(check.task.getBody()).isEqualTo(body(part("g1", false, "boots", "Boots", "scarf")));
        assertThat(faults(key("g1", "boots", "Boots", "Boots")))
                .containsExactly(new Violation("parts[0].key", "duplicate"));
    }

    // Parsing wrote the word in its own way, so the spelling of the bank is another text with the same form.
    @Test
    void aNewAnswerThatRepeatsOneOfParsingInAnotherFormIsGivenTwiceWhicheverStandsFirst() {
        check.exerciseOf("gap_bank", body(part("g1", false, "Boots")));

        assertThat(faults(key("g1", "Boots", "BOOTS"))).containsExactly(new Violation("parts[0].key", "duplicate"));
        assertThat(faults(key("g1", "BOOTS", "Boots"))).containsExactly(new Violation("parts[0].key", "duplicate"));
    }

    // Parsing gave two forms of one word and the bank has two: the pair that neither of them has is a repeat.
    @Test
    void threeFormsOfOneWordAreJudgedTheSameInEveryOrder() {
        ReflectionTestUtils.setField(
                check.exercise,
                "sharedBody",
                Map.of("bank", List.of(Map.of("text", "boots"), Map.of("text", "BOOTS"))));
        check.task.correct(body(part("g1", false, "boots", "Boots")));

        for (List<String> order : List.of(
                List.of("boots", "Boots", "BOOTS"),
                List.of("boots", "BOOTS", "Boots"),
                List.of("Boots", "boots", "BOOTS"),
                List.of("Boots", "BOOTS", "boots"),
                List.of("BOOTS", "boots", "Boots"),
                List.of("BOOTS", "Boots", "boots"))) {
            assertThat(faults(new PartCorrection("g1", order, null)))
                    .as("%s", order)
                    .containsExactly(new Violation("parts[0].key", "duplicate"));
        }
    }

    // Counted as a reader counts: the last letter takes two units of a Java string.
    @Test
    void anAnswerIsMeasuredInCharacters() {
        String longest = "b".repeat(299) + "\uD835\uDC00";

        assertThat(faults(key("g1", longest))).containsExactly(new Violation("parts[0].key", "not-in-bank"));
        assertThat(faults(key("g1", longest + "b"))).containsExactly(new Violation("parts[0].key", "size"));
        assertThat(faults(key("g1", "hat", longest + "b")))
                .containsExactly(new Violation("parts[0].key", "not-in-bank"), new Violation("parts[0].key", "size"));
    }

    // To bring millions of characters to the compared form takes seconds, and the whole material would wait for them.
    @Test
    void aTextLongerThanAnAnswerIsNotComparedByItsForm() {
        ReflectionTestUtils.setField(check.exercise, "sharedBody", Map.of("bank", List.of(Map.of("text", "a boot"))));
        String spread = "a" + " ".repeat(300) + "boot";

        assertThat(faults(key("g1", "a  boot", spread))).containsExactly(new Violation("parts[0].key", "size"));
        assertThat(faults(key("g1", spread, spread))).containsExactly(new Violation("parts[0].key", "size"));
    }

    // The answer given out by the API is sent back as it is when another one is added beside it.
    @Test
    void aWordOfTheBankOrOfParsingHasNoLimitOfLength() {
        String ofTheBank = "a".repeat(300) + "!";
        String ofParsing = "c".repeat(301);
        ReflectionTestUtils.setField(
                check.exercise,
                "sharedBody",
                Map.of("bank", List.of(Map.of("text", ofTheBank), Map.of("text", "scarf"))));
        check.task.correct(body(part("g1", false, ofParsing)));

        correct(key("g1", ofParsing, ofTheBank));
        correct(key("g1", ofParsing, ofTheBank, "scarf"));

        assertThat(check.task.getBody()).isEqualTo(body(part("g1", false, ofParsing, ofTheBank, "scarf")));
    }

    @Test
    void twoPartsChangedByOneRequestEachCloseTheirOwnPlace() {
        for (List<PartCorrection> order : List.of(
                List.of(key("g1", "scarf"), key("g2", "boots")), List.of(key("g2", "boots"), key("g1", "scarf")))) {
            check.flags.clear();
            check.exerciseOf("gap_bank", body(part("g1", false, "boots"), part("g2", false, "slippers")));
            Flag onTheFirst = check.flagOnTask("multiple_answers", "g1", null);
            Flag onTheTask = check.flagOnTask("text_in_image", null, null);

            correct(order.toArray(PartCorrection[]::new));

            assertThat(check.task.getBody()).isEqualTo(body(part("g1", false, "scarf"), part("g2", false, "boots")));
            assertThat(check.flags).hasSize(3).startsWith(onTheFirst, onTheTask);
            assertCorrected(onTheFirst, "boots");
            assertCorrected(onTheTask, null);
            assertThat(check.flags.getLast().getPlaceInTask()).isEqualTo("g2");
            assertCorrected(check.flags.getLast(), "slippers");
        }
    }

    // The other requests of the material wait all this time.
    @ParameterizedTest
    @ValueSource(ints = {1, 20, 200})
    void theNumberOfReadsDoesNotGrowWithTheChangedParts(int count) {
        List<Map<String, Object>> parts = new ArrayList<>();
        List<PartCorrection> corrections = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            parts.add(part("p" + i, false, "boots"));
            corrections.add(key("p" + i, "scarf"));
        }
        check.exerciseOf("gap_bank", Map.of("parts", parts));

        correct(corrections.toArray(PartCorrection[]::new));

        assertThat(check.readsForNewFlags).containsExactly("reason", "codes");
        assertThat(check.flags).hasSize(count).extracting(Flag::getPublicCode).doesNotHaveDuplicates();
    }

    // The dash stands for "no article", and two words of a bank may differ in the case alone.
    @Test
    void aWordOfTheBankIsTakenByItsVeryTextFirst() {
        ReflectionTestUtils.setField(
                check.exercise,
                "sharedBody",
                Map.of(
                        "bank",
                        List.of(
                                Map.of("text", "polish"),
                                Map.of("text", "Polish"),
                                Map.of("text", "\u2013"),
                                Map.of("text", "-"),
                                Map.of("id", "no text"))));

        correct(key("g1", " \u2013 "));
        assertThat(check.task.getBody()).isEqualTo(body(part("g1", false, "\u2013"), part("g2", false)));
        correct(key("g1", "Polish", "polish", "\u2013", "-"));
        assertThat(check.task.getBody())
                .isEqualTo(body(part("g1", false, "Polish", "polish", "\u2013", "-"), part("g2", false)));
        correct(key("g1", "POLISH"));
        assertThat(check.task.getBody()).isEqualTo(body(part("g1", false, "polish"), part("g2", false)));
        assertThat(faults(key("g1", "..."))).containsExactly(new Violation("parts[0].key", "not-in-bank"));
    }

    @Test
    void aSignOfTheBankStandsBesideAnotherSignAndAWordKeepsTheSpacesOfTheBank() {
        check.exerciseOf("gap_bank", body(part("g1", false, "...")));
        ReflectionTestUtils.setField(
                check.exercise,
                "sharedBody",
                Map.of("bank", List.of(Map.of("text", "\u2013"), Map.of("text", "boots "))));

        correct(key("g1", "...", "\u2013", "boots "));

        assertThat(check.task.getBody()).isEqualTo(body(part("g1", false, "...", "\u2013", "boots ")));
        assertThat(faults(key("g1", "\u2013", " \u2013"))).containsExactly(new Violation("parts[0].key", "duplicate"));
    }

    @Test
    void aPartWithoutAnAnswerCannotBecomeAnExample() {
        assertThat(faults(new PartCorrection("g2", null, true)))
                .containsExactly(new Violation("parts[0].key", "missing"));
    }

    @Test
    void aChangedPartThatBreaksTheSchemaIsNamed() {
        check.exerciseOf(
                "gap_bank",
                Map.of(
                        "parts",
                        List.of(Map.of("id", "g1", "key", List.of("boots"), "isExample", false, "position", -1))));

        assertThat(faults(key("g1", "scarf"))).containsExactly(new Violation("parts[0]", "invalid"));
    }

    @Test
    void anExerciseWithoutABankTakesNoNewAnswer() {
        check.exerciseOf("gap_bank", HALF_ANSWERED);
        ReflectionTestUtils.setField(check.exercise, "sharedBody", null);

        assertThat(faults(key("g1", "scarf"))).containsExactly(new Violation("parts[0].key", "not-in-bank"));
    }

    @Test
    void theFormIsCheckedBeforeAnyQuestionToTheDatabase() {
        assertThat(faults()).containsExactly(new Violation("parts", "missing"));
        assertThat(faults(Collections.nCopies(201, key("g1", "boots")).toArray(PartCorrection[]::new)))
                .containsExactly(new Violation("parts", "size"));
        assertThat(faults(
                        null,
                        new PartCorrection(null, null, true),
                        key("g1"),
                        key("g1", "boots"),
                        key("g3", "boots", " "),
                        new PartCorrection("g4", Arrays.asList("boots", null), null),
                        key("g5", "\u00A0\u200B"),
                        new PartCorrection("g6", Collections.nCopies(101, "boots"), null)))
                .containsExactly(
                        new Violation("parts[0]", "missing"),
                        new Violation("parts[1].id", "missing"),
                        new Violation("parts[2].key", "missing"),
                        new Violation("parts[3].id", "duplicate"),
                        new Violation("parts[4].key", "not-blank"),
                        new Violation("parts[5].key", "not-blank"),
                        new Violation("parts[6].key", "not-blank"),
                        new Violation("parts[7].key", "size"));
        assertThat(check.steps).isEmpty();
    }

    @Test
    void theLargestFormIsRead() {
        List<PartCorrection> parts = new ArrayList<>();
        parts.add(new PartCorrection("g0", Collections.nCopies(100, "b".repeat(300)), null));
        for (int i = 1; i < 200; i++) {
            parts.add(new PartCorrection("g" + (i + 100), null, null));
        }

        assertThat(faults(parts.toArray(PartCorrection[]::new)))
                .hasSize(200)
                .allMatch(fault -> fault.code().equals("unknown"));
    }

    @Test
    void anExerciseWithoutARuleOfCorrectionIsRefused() {
        check.exerciseOf(null, HALF_ANSWERED);
        assertThat(refusal(OWNER, EXERCISE, 1)).isEqualTo(ErrorCode.EXERCISE_NOT_CORRECTABLE);

        check.exerciseOf("single_choice", HALF_ANSWERED);
        assertThat(refusal(OWNER, EXERCISE, 1)).isEqualTo(ErrorCode.EXERCISE_NOT_CORRECTABLE);
    }

    @Test
    void aTaskOfAnotherUserAMissingNumberAndOneThatHasGoneDuringTheWaitAreMissing() {
        assertThat(refusal(OWNER + 1, EXERCISE, 1)).isEqualTo(ErrorCode.EXERCISE_NOT_FOUND);
        assertThat(refusal(OWNER, EXERCISE, 2)).isEqualTo(ErrorCode.EXERCISE_NOT_FOUND);
        check.isGoneUnderTheLock = true;
        assertThat(refusal(OWNER, EXERCISE, 1)).isEqualTo(ErrorCode.EXERCISE_NOT_FOUND);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "eeeeeeeeee", "short"})
    void aValueThatCannotBeACodeIsMissingWithoutAQuestionToTheDatabase(String code) {
        assertThat(refusal(OWNER, code, 1)).isEqualTo(ErrorCode.EXERCISE_NOT_FOUND);
        assertThat(check.steps).isEmpty();
    }

    private static void assertCorrected(Flag flag, String earlierAnswer) {
        assertThat(flag.getStatus()).isEqualTo(FlagStatus.CORRECTED);
        assertThat(flag.getOriginalValue()).isEqualTo(earlierAnswer);
        assertThat(flag.getClosedAt()).isEqualTo(NOW).isAfter(PLACED);
    }

    private TaskRow correct(PartCorrection... parts) {
        return check.correction().correct(OWNER, EXERCISE, 1, Arrays.asList(parts));
    }

    private List<Violation> faults(PartCorrection... parts) {
        AnswerCorrection correction = check.correction();
        List<PartCorrection> sent = Arrays.asList(parts);
        return catchThrowableOfType(InvalidInputException.class, () -> correction.correct(OWNER, EXERCISE, 1, sent))
                .getViolations();
    }

    private ErrorCode refusal(long userId, String code, int number) {
        AnswerCorrection correction = check.correction();
        List<PartCorrection> parts = List.of(key("g1", "scarf"));
        return catchThrowableOfType(RefusalException.class, () -> correction.correct(userId, code, number, parts))
                .getErrorCode();
    }

    private static PartCorrection key(String id, String... answers) {
        return new PartCorrection(id, List.of(answers), null);
    }

    @SafeVarargs
    private static Map<String, Object> body(Map<String, Object>... parts) {
        return Map.of("parts", List.of(parts));
    }

    private static Map<String, Object> part(String id, boolean isExample, String... key) {
        return Map.of("id", id, "key", List.of(key), "isExample", isExample);
    }
}
