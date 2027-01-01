package io.github.samitovaekaterina.ilp.materials.web;

import static io.github.samitovaekaterina.ilp.materials.TestLibrary.CODE;
import static io.github.samitovaekaterina.ilp.materials.TestLibrary.OWNER;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseRow;
import io.github.samitovaekaterina.ilp.materials.model.ExerciseStatus;
import io.github.samitovaekaterina.ilp.materials.model.FlagRow;
import io.github.samitovaekaterina.ilp.materials.model.FlagStatus;
import io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus;
import io.github.samitovaekaterina.ilp.materials.model.ReasonCount;
import io.github.samitovaekaterina.ilp.materials.model.SharedBodyRow;
import io.github.samitovaekaterina.ilp.materials.model.ShownRun;
import io.github.samitovaekaterina.ilp.materials.model.TaskNumbers;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import io.github.samitovaekaterina.ilp.materials.service.TestParsingCheck;
import io.github.samitovaekaterina.ilp.materials.web.FlaggedPlacesResponse.CheckedTask;
import io.github.samitovaekaterina.ilp.materials.web.FlaggedPlacesResponse.Content;
import io.github.samitovaekaterina.ilp.materials.web.FlaggedPlacesResponse.FlaggedExercise;
import io.github.samitovaekaterina.ilp.materials.web.FlaggedPlacesResponse.Place;
import io.github.samitovaekaterina.ilp.materials.web.ParsingReportResponse.Reason;
import io.github.samitovaekaterina.ilp.materials.web.ParsingReportResponse.Tasks;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.core.Authentication;

class ParsingCheckControllerTest {

    private static final Authentication ANNA =
            new SignedInUser(OWNER, "anna@example.com", Set.of(Role.LEARNER)).toAuthentication();

    private final TestParsingCheck check = new TestParsingCheck();

    @Test
    void theReportIsAnsweredWithTheTasksThatAreNeitherFlaggedNorWithoutATypeAsRecognized() {
        check.material(ProcessingStatus.PARSED, 6, 3, 2, true);
        check.run = new ShownRun(TestParsingCheck.RUN, List.of(4, 9));
        check.tasks = new TaskNumbers(24, 1, 5);
        check.ready = 4;
        check.reasons.add(new ReasonCount("multiple_answers", 3));

        assertThat(controller().ownReport(CODE, ANNA))
                .isEqualTo(new ParsingReportResponse(
                        CODE,
                        "Unit 5",
                        new Tasks(24, 18, 5, 1),
                        List.of(new Reason("multiple_answers", 3)),
                        List.of(4, 9),
                        3,
                        4,
                        6,
                        2,
                        true));
    }

    @Test
    void aPlaceIsAnsweredWithTheWordsOfItsStateAndItsActions() {
        check.material(ProcessingStatus.PARSED, 1, 2, 0, true);
        check.ready = 4;
        TaskRow task = new TaskRow(5L, 3, "She wears ___.", Map.of("parts", List.of()), 7);
        check.exercises.add(new ExerciseRow(
                5L, "EEEEEEEEEE", "2B", "Shoes", "Fill in.", 6, ExerciseStatus.APPROVED, false, "gap_bank", 2));
        check.taskRows.add(task);
        check.flagsOnTasks.add(
                new FlagRow(9L, "FFFFFFFFFF", 5L, 3, "g2", "key_not_matched", FlagStatus.PENDING, "boots"));

        assertThat(controller().ownPlaces(CODE, ANNA))
                .isEqualTo(new FlaggedPlacesResponse(
                        2,
                        4,
                        List.of(new Place(
                                "FFFFFFFFFF",
                                "key_not_matched",
                                false,
                                List.of("correct", "exclude"),
                                7,
                                "g2",
                                "boots",
                                new FlaggedExercise("EEEEEEEEEE", "2B", "Shoes", "Fill in.", "approved", true),
                                new CheckedTask(3, "She wears ___.", task.body()),
                                null))));
    }

    @Test
    void anExerciseWithoutATypeIsAnsweredWithItsContent() {
        check.material(ProcessingStatus.PARSED, 1, 0, 0, true);
        Map<String, Object> bank = Map.of("bank", List.of("boots"));
        check.exercises.add(
                new ExerciseRow(5L, "EEEEEEEEEE", null, null, null, 6, ExerciseStatus.DRAFT, false, null, 0));
        check.taskRows.add(new TaskRow(5L, 1, "one", Map.of(), 6));
        check.sharedBodies.add(new SharedBodyRow(5L, bank));
        check.flagsOnExercises.add(
                new FlagRow(9L, "FFFFFFFFFF", 5L, null, null, "type_not_recognized", FlagStatus.PENDING, null));

        assertThat(controller().ownPlaces(CODE, ANNA).places())
                .containsExactly(new Place(
                        "FFFFFFFFFF",
                        "type_not_recognized",
                        false,
                        List.of("exclude"),
                        6,
                        null,
                        null,
                        new FlaggedExercise("EEEEEEEEEE", null, null, null, "draft", false),
                        null,
                        new Content(bank, List.of(new CheckedTask(1, "one", Map.of())))));
    }

    @Test
    void theExercisesAreAnsweredInTheOrderTheyAreRead() {
        check.material(ProcessingStatus.PARSED, 2, 1, 0, true);
        check.exercises.add(
                new ExerciseRow(5L, "EEEEEEEEEE", "1", "Shoes", "Read.", 2, ExerciseStatus.DRAFT, true, "word", 1));
        check.exercises.add(
                new ExerciseRow(4L, "GGGGGGGGGG", null, null, null, 3, ExerciseStatus.APPROVED, false, null, 0));

        assertThat(controller().ownExercises(CODE, ANNA))
                .containsExactly(
                        new MaterialExerciseResponse("EEEEEEEEEE", "1", "Shoes", "Read.", 2, "draft", true, "word", 1),
                        new MaterialExerciseResponse("GGGGGGGGGG", null, null, null, 3, "approved", false, null, 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ownReport", "ownPlaces", "ownExercises"})
    void everyAddressNamesTheRefusalsOfAMissingMaterialAndOfOneThatIsNotParsed(String method)
            throws NoSuchMethodException {
        Refuses named = ParsingCheckController.class
                .getMethod(method, String.class, Authentication.class)
                .getAnnotation(Refuses.class);

        assertThat(named.value()).containsExactly(ErrorCode.MATERIAL_NOT_FOUND, ErrorCode.MATERIAL_NOT_PARSED);
    }

    private ParsingCheckController controller() {
        return new ParsingCheckController(
                check.reports(), check.places(), check.exercises(), check.approval(null, null));
    }
}
