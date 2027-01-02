package io.github.samitovaekaterina.ilp.materials.service;

import static io.github.samitovaekaterina.ilp.materials.TestLibrary.CODE;
import static io.github.samitovaekaterina.ilp.materials.TestLibrary.LANGUAGE;
import static io.github.samitovaekaterina.ilp.materials.TestLibrary.OWNER;
import static io.github.samitovaekaterina.ilp.reference.TestScales.scale;
import static io.github.samitovaekaterina.ilp.reference.TestScales.scaleOfType;
import static io.github.samitovaekaterina.ilp.reference.TestScales.word;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.materials.model.Exercise;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseHeading;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseStatus;
import io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import io.github.samitovaekaterina.ilp.materials.web.ApprovalRequest;
import io.github.samitovaekaterina.ilp.materials.web.ApprovalResponse;
import io.github.samitovaekaterina.ilp.materials.web.ParsingCheckController;
import io.github.samitovaekaterina.ilp.reference.TestLanguages;
import io.github.samitovaekaterina.ilp.reference.TestScales;
import io.github.samitovaekaterina.ilp.reference.model.ExerciseType;
import io.github.samitovaekaterina.ilp.reference.model.RecognitionPurpose;
import io.github.samitovaekaterina.ilp.reference.model.Scale;
import io.github.samitovaekaterina.ilp.reference.repository.ExerciseTypeRepository;
import io.github.samitovaekaterina.ilp.reference.service.ScaleService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;

class MaterialApprovalTest {

    private static final long GAPS = 1;

    private static final long TEXT = 2;

    private static final long WITHOUT_SCALES = 3;

    private static final long TYPED_GAPS = 4;

    private static final Map<String, Object> LIST = Map.of("type", "array");

    private static final Map<String, Object> BANK = Map.of("bank", List.of(Map.of("id", "w1", "text", "boots")));

    private final Scale vocabulary = scale(1, "vocabulary");

    private final Scale grammar = scale(2, "grammar");

    private final Scale writing = scale(3, "writing");

    private final TestParsingCheck check = new TestParsingCheck();

    /** What is read of the catalogue, in the order of reading. */
    private final List<String> readings = new ArrayList<>();

    private final ScaleService scales = new ScaleService(
            TestScales.scales(readings::add, vocabulary, grammar, writing),
            TestScales.scalesOfTypes(
                    readings::add,
                    scaleOfType(GAPS, vocabulary),
                    scaleOfType(TEXT, writing),
                    scaleOfType(TYPED_GAPS, vocabulary)),
            TestScales.words(
                    readings::add,
                    word(
                            TestLanguages.language(LANGUAGE, "en", "English"),
                            RecognitionPurpose.SCALE_NAMED,
                            "grammar",
                            grammar)));

    @BeforeEach
    void prepareAMaterialWithoutPlacesToCheck() {
        check.material(ProcessingStatus.PARSED, 5, 0, 2, true);
    }

    // Two types at once: each exercise gets the scales of its own type, not those of its neighbour.
    @Test
    void theReadyExercisesAreApprovedWithTheScalesOfTheirOwnTypes() {
        Exercise gaps = ready(10, GAPS, BANK, "Fill in.", key("boots"));
        Exercise text = ready(11, TEXT, null, "Write.", Map.of());

        assertThat(approve(null)).isEqualTo(new ApprovalNumbers(4, 0, 0));

        assertThat(List.of(gaps, text)).allMatch(exercise -> exercise.getStatus() == ExerciseStatus.APPROVED);
        assertThat(written()).containsExactlyInAnyOrder("10 1", "11 3");
        assertThat(check.library.questions)
                .containsExactly("number " + CODE, "lock 1", "row " + CODE, "ready", "tasks");
    }

    @Test
    void theAnswerOfTheAddressHasTheNumbersAfterTheApproval() {
        check.material(ProcessingStatus.PARSED, 5, 3, 2, true);
        ready(10, GAPS, BANK, "Fill in.", key("boots"));
        ParsingCheckController controller = new ParsingCheckController(
                check.reports(), check.places(), check.exercises(), check.approval(new Types(), scales));
        Authentication anna = new SignedInUser(OWNER, "anna@example.com", Set.of(Role.LEARNER)).toAuthentication();

        assertThat(controller.approve(CODE, new ApprovalRequest("ready"), anna))
                .isEqualTo(new ApprovalResponse(3, 3, 0));
    }

    @Test
    void aWordOfTheInstructionAndAChangedFormOfABankWordTellTheScales() {
        ready(10, GAPS, BANK, "Practise your grammar.", key("boots"));
        ready(11, GAPS, BANK, "Fill in.", key("booted"));

        approve("all");

        assertThat(written()).containsExactlyInAnyOrder("10 2", "11 1", "11 2");
    }

    // In a choice the key holds the labels of the options: a label is no changed form of the word in brackets.
    @Test
    void theKeyOfAnotherTypeIsNotReadAsWords() {
        Exercise exercise = ready(10, TEXT, null, "Choose.", key("a"));
        check.readyTasks.set(0, new TaskRow(exercise.getId(), 1, "He ___ (go) home.", key("a"), 1));

        approve("all");

        assertThat(written()).containsExactly("10 3");
    }

    @Test
    void theCatalogueIsReadOnceWhateverTheNumberOfExercises() {
        for (int i = 0; i < 20; i++) {
            boolean gaps = i % 2 == 0;
            ready(10 + i, gaps ? GAPS : TEXT, gaps ? BANK : null, "Fill in.", key("boots"));
        }

        approve("all");

        assertThat(check.links).hasSize(20);
        assertThat(readings)
                .containsExactlyInAnyOrder(
                        "type 1", "type 2", "findAll", "findAllWithScales", "findWithScalesByLanguageAndPurposes");
        assertThat(check.library.questions).hasSize(5);
    }

    @Test
    void allExercisesAreRefusedWhileAPlaceIsNotCheckedWithTheNumberOfTheReadyOnes() {
        check.material(ProcessingStatus.PARSED, 5, 3, 2, true);
        Exercise exercise = ready(10, GAPS, BANK, "Fill in.", key("boots"));

        for (String mode : new String[] {null, "all"}) {
            RefusalException refusal = refusal(OWNER, CODE, mode);
            assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.PLACES_NOT_CHECKED);
            assertThat(refusal.getDetails()).isEqualTo(Map.of("pendingFlagCount", 3L, "readyExerciseCount", 1L));
        }
        assertThat(exercise.getStatus()).isEqualTo(ExerciseStatus.DRAFT);
        assertThat(check.links).isEmpty();
    }

    @Test
    void theReadyOnesAreApprovedWhilePlacesAreLeft() {
        check.material(ProcessingStatus.PARSED, 5, 3, 2, true);
        ready(10, GAPS, BANK, "Fill in.", key("boots"));

        assertThat(approve("ready")).isEqualTo(new ApprovalNumbers(3, 3, 0));
    }

    // With places to check the number of them is the answer, also when no exercise is ready.
    @Test
    void whenNothingIsReadyTheReasonIsThePlacesOrThatThereIsNothing() {
        assertThat(refusal(OWNER, CODE, "all").getErrorCode()).isEqualTo(ErrorCode.NOTHING_TO_APPROVE);

        check.material(ProcessingStatus.PARSED, 5, 3, 2, true);
        assertThat(refusal(OWNER, CODE, "ready").getErrorCode()).isEqualTo(ErrorCode.NOTHING_TO_APPROVE);
        assertThat(refusal(OWNER, CODE, "all").getDetails())
                .isEqualTo(Map.of("pendingFlagCount", 3L, "readyExerciseCount", 0L));
    }

    @Test
    void everyDamagedExerciseIsNamedAndNoneIsApproved() {
        Exercise whole = ready(10, GAPS, BANK, "Fill in.", key("boots"));
        ready(11, GAPS, BANK, "Fill in.", Map.of("parts", "no list"));
        ready(12, GAPS, null, "Fill in.", key("boots"));
        // The type of a text shares nothing, so there is nothing to miss.
        ready(13, TEXT, null, "Write.", key("boots"));
        // A shared part that the type does not describe would reach the learner unchecked.
        ready(14, TEXT, BANK, "Write.", key("boots"));

        RefusalException refusal = refusal(OWNER, CODE, "all");

        assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.EXERCISE_BODY_INVALID);
        assertThat(refusal.getDetails()).isEqualTo(Map.of("exercises", List.of("CODE11", "CODE12", "CODE14")));
        assertThat(whole.getStatus()).isEqualTo(ExerciseStatus.DRAFT);
        assertThat(check.links).isEmpty();
    }

    // Such an exercise would open empty: a task is what a learner answers.
    @Test
    void anExerciseWithoutTasksIsDamaged() {
        Exercise whole = ready(10, TEXT, null, "Write.", key("boots"));
        ready(11, TEXT, null, "Write.", key("boots"));
        check.readyTasks.removeIf(task -> task.exerciseRowId() == 11);

        RefusalException refusal = refusal(OWNER, CODE, "ready");

        assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.EXERCISE_BODY_INVALID);
        assertThat(refusal.getDetails()).isEqualTo(Map.of("exercises", List.of("CODE11")));
        assertThat(whole.getStatus()).isEqualTo(ExerciseStatus.DRAFT);
    }

    // Eight types of the catalogue describe a shared part and demand nothing in it.
    @Test
    void aSharedPartThatTheSchemaDoesNotDemandMayBeMissingButNotDamaged() {
        Exercise without = ready(10, TYPED_GAPS, null, "Write the word.", key("boots"));

        approve("all");

        assertThat(without.getStatus()).isEqualTo(ExerciseStatus.APPROVED);

        ready(11, TYPED_GAPS, Map.of("bank", "no list"), "Write the word.", key("boots"));
        assertThat(refusal(OWNER, CODE, "all").getDetails()).isEqualTo(Map.of("exercises", List.of("CODE11")));
    }

    @Test
    void aTypeWithoutAScaleIsAFaultOfTheCatalogueAndNotOfTheAuthor() {
        ready(10, WITHOUT_SCALES, null, "Do it.", Map.of());

        assertThatIllegalArgumentException().isThrownBy(() -> approve("all"));
        assertThat(check.links).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ALL", "everything"})
    void anUnknownModeIsRefusedBeforeAnyQuestionToTheDatabase(String mode) {
        assertThat(catchThrowableOfType(InvalidInputException.class, () -> approve(mode))
                        .getViolations())
                .containsExactly(new Violation("mode", "unknown"));
        assertThat(check.library.questions).isEmpty();
    }

    @Test
    void aMaterialOfAnotherUserIsMissingAndOneThatIsNotParsedIsNotApproved() {
        assertThat(refusal(OWNER + 1, CODE, "all").getErrorCode()).isEqualTo(ErrorCode.MATERIAL_NOT_FOUND);

        check.material(ProcessingStatus.PROCESSING, 0, 0, 0, false);
        assertThat(refusal(OWNER, CODE, "all").getErrorCode()).isEqualTo(ErrorCode.MATERIAL_NOT_PARSED);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"k7wqm2xr9a", "short"})
    void aValueThatCannotBeACodeIsMissingWithoutAQuestionToTheDatabase(String code) {
        assertThat(refusal(OWNER, code, "all").getErrorCode()).isEqualTo(ErrorCode.MATERIAL_NOT_FOUND);
        assertThat(check.library.questions).isEmpty();
    }

    private ApprovalNumbers approve(String mode) {
        return check.approval(new Types(), scales).approve(OWNER, CODE, mode);
    }

    private RefusalException refusal(long userId, String code, String mode) {
        MaterialApproval approval = check.approval(new Types(), scales);
        return catchThrowableOfType(RefusalException.class, () -> approval.approve(userId, code, mode));
    }

    private Exercise ready(
            long id, long type, Map<String, Object> sharedBody, String instruction, Map<String, Object> body) {
        Exercise exercise =
                new Exercise(null, type, new ExerciseHeading(null, null, instruction), sharedBody, 1, "CODE" + id);
        ReflectionTestUtils.setField(exercise, "id", id);
        check.readyExercises.add(exercise);
        check.readyTasks.add(new TaskRow(id, 1, "She wears ___.", body, 1));
        return exercise;
    }

    private static Map<String, Object> key(String answer) {
        return Map.of("parts", List.of(Map.of("id", "g1", "key", List.of(answer), "isExample", false)));
    }

    private List<String> written() {
        return check.links.stream()
                .map(link -> link.getExercise().getId() + " " + link.getScaleId())
                .toList();
    }

    /** A gap with a word bank, a text that shares nothing, typed gaps that may share, and a type to which the catalogue gives no scale. */
    private final class Types implements ExerciseTypeRepository {

        @Override
        public Optional<ExerciseType> findById(Long id) {
            readings.add("type " + id);
            Map<String, Object> sections = new HashMap<>();
            sections.put("body", Map.of("type", "object", "properties", Map.of("parts", LIST)));
            if (id == GAPS) {
                sections.put("shared_body", Map.of("type", "object", "required", List.of("bank")));
            }
            if (id == TYPED_GAPS) {
                sections.put("shared_body", Map.of("type", "object", "properties", Map.of("bank", LIST)));
            }
            ExerciseType type = new ExerciseType() {};
            ReflectionTestUtils.setField(type, "code", id == GAPS ? "gap_bank" : "free_text");
            ReflectionTestUtils.setField(type, "bodySchema", Map.of("properties", sections));
            return Optional.of(type);
        }

        @Override
        public List<ExerciseType> findAll() {
            throw new AssertionError("An approval reads only the types of its exercises");
        }
    }
}
