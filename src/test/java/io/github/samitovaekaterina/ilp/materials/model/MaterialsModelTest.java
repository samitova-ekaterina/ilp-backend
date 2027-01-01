package io.github.samitovaekaterina.ilp.materials.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/** What the table classes keep and refuse by themselves, without a database. */
class MaterialsModelTest {

    private static final Instant NOW = Instant.parse("2026-12-01T08:30:00Z");

    private final ParsingRun run = new ParsingRun(null, NOW);

    @Test
    void aBodyChangesNeitherWithTheValueItWasMadeOfNorThroughTheValueItGives() {
        List<Object> parts = new ArrayList<>(List.of("a part"));
        Map<String, Object> body = new HashMap<>(Map.of("parts", parts));
        Task task = new Task(null, 1, "She wears ____.", body, 3, 2);

        parts.clear();
        List<?> given = (List<?>) task.getBody().get("parts");

        assertThatThrownBy(given::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThat(task.getBody()).isEqualTo(Map.of("parts", List.of("a part")));
    }

    @Test
    void aSharedBodyChangesNeitherWithTheValueItWasMadeOfNorThroughTheValueItGives() {
        List<Object> bank = new ArrayList<>(List.of("boots"));
        Map<String, Object> sharedBody = new HashMap<>(Map.of("bank", bank));
        Exercise exercise = new Exercise(run, 1L, null, sharedBody, 3, "CODE");

        bank.clear();
        List<?> given = (List<?>) exercise.getSharedBody().get("bank");

        assertThatThrownBy(given::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThat(exercise.getSharedBody()).isEqualTo(Map.of("bank", List.of("boots")));
    }

    @Test
    void anExerciseWithoutASharedPartGivesNone() {
        assertThat(new Exercise(run, 1L, null, null, 3, "CODE").getSharedBody()).isNull();
    }

    @Test
    void aCorrectedBodyIsKeptAsACopy() {
        List<Object> parts = new ArrayList<>(List.of("first"));
        Task task = new Task(new Exercise(run, 1L, null, null, 3, "CODE"), 1, "Text", Map.of("parts", parts), 3, 1);
        List<Object> corrected = new ArrayList<>(List.of("second"));

        task.correct(Map.of("parts", corrected));
        corrected.add("third");

        assertThat(task.getBody()).isEqualTo(Map.of("parts", List.of("second")));
    }

    @Test
    void onlyADraftWithATypeIsApprovedAndOnlyOnce() {
        Exercise draft = new Exercise(run, 1L, null, null, 3, "CODE");
        Exercise withoutAType = new Exercise(run, null, null, null, 3, "CODE");
        Exercise excluded = new Exercise(run, 1L, null, null, 3, "CODE");
        ReflectionTestUtils.setField(excluded, "excludedAt", NOW);

        draft.approve();

        assertThat(draft.getStatus()).isEqualTo(ExerciseStatus.APPROVED);
        assertThatThrownBy(draft::approve).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(withoutAType::approve).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(excluded::approve).isInstanceOf(IllegalStateException.class);
        assertThat(withoutAType.getStatus()).isEqualTo(ExerciseStatus.DRAFT);
    }

    @Test
    void aNewLinkIsEqualOnlyToItselfAndASavedOneToEveryReadingOfItsRow() {
        ExerciseSupportMaterial first = link(1L, 2L);
        ExerciseSupportMaterial second = link(1L, 2L);
        ExerciseSupportMaterial saved = saved(link(1L, 2L));
        ExerciseSupportMaterial readAgain = saved(link(1L, 2L));
        ExerciseSupportMaterial same = first;

        assertThat(first).isEqualTo(same).isNotEqualTo(second).isNotEqualTo(saved);
        assertThat(saved).isNotEqualTo(first).isEqualTo(readAgain).hasSameHashCodeAs(readAgain);
        assertThat(saved).isNotEqualTo(saved(link(1L, 3L))).isNotEqualTo(saved(link(3L, 2L)));
    }

    @Test
    void aNewScaleOfAnExerciseIsEqualOnlyToItselfAndASavedOneToEveryReadingOfItsRow() {
        ExerciseScale first = scaleOf(1L, 2L);
        ExerciseScale second = scaleOf(1L, 2L);
        ExerciseScale saved = saved(scaleOf(1L, 2L));
        ExerciseScale readAgain = saved(scaleOf(1L, 2L));
        ExerciseScale same = first;

        assertThat(first).isEqualTo(same).isNotEqualTo(second).isNotEqualTo(saved);
        assertThat(saved).isNotEqualTo(first).isEqualTo(readAgain).hasSameHashCodeAs(readAgain);
        assertThat(saved).isNotEqualTo(saved(scaleOf(1L, 3L))).isNotEqualTo(saved(scaleOf(3L, 2L)));
    }

    @Test
    void aScaleOfAnExerciseKeepsTheNumbersOfBothAndIsNewUntilItIsWritten() {
        ExerciseScale link = scaleOf(1L, 2L);

        assertThat(link.getId()).isEqualTo(new ExerciseScale.Key(1L, 2L));
        assertThat(link.getExercise().getId()).isEqualTo(1L);
        assertThat(link.getScaleId()).isEqualTo(2L);
        assertThat(link.isNew()).isTrue();
        assertThat(saved(link).isNew()).isFalse();
    }

    @Test
    void aScaleIsNotGivenToAnExerciseThatIsNotSavedNorWithoutItsOwnNumber() {
        Exercise notSaved = new Exercise(run, 1L, null, null, 3, "CODE");
        Exercise saved = scaleOf(1L, 2L).getExercise();

        assertThatThrownBy(() -> new ExerciseScale(notSaved, 2L))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("The exercise is not saved");
        assertThatThrownBy(() -> new ExerciseScale(saved, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("The scale is not named");
    }

    @Test
    void aLinkToATextIsRefused() {
        assertRefused(
                () -> SupportMaterial.link(run, SupportKind.TEXT, null, "https://example.org", 1),
                "A link leads to a video or an audio, not to a text");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void aSupportingMaterialWithoutWhatItsOriginRequiresIsRefused(String nothing) {
        assertRefused(() -> SupportMaterial.text(run, null, nothing, 1), "A supporting text has no text");
        assertRefused(() -> SupportMaterial.link(run, SupportKind.VIDEO, null, nothing, 1), "A link has no address");
    }

    @Test
    void aSupportingMaterialThatWasNotFoundHasATitle() {
        assertRefused(
                () -> SupportMaterial.missing(run, SupportKind.TEXT, null),
                "A supporting material that was not found has no title");
    }

    @ParameterizedTest
    @EnumSource(SupportKind.class)
    void aSupportingMaterialThatWasNotFoundKeepsItsKindAndItsTitle(SupportKind kind) {
        SupportMaterial missing = SupportMaterial.missing(run, kind, "Track 7");

        assertThat(missing.getKind()).isEqualTo(kind);
        assertThat(missing.getTitle()).isEqualTo("Track 7");
    }

    @ParameterizedTest
    @EnumSource(value = SupportKind.class, names = "TEXT", mode = EnumSource.Mode.EXCLUDE)
    void aLinkKeepsItsKindItsTitleAndItsAddress(SupportKind kind) {
        SupportMaterial link = SupportMaterial.link(run, kind, "Track 7", "https://example.org/7", 1);

        assertThat(link.getKind()).isEqualTo(kind);
        assertThat(link.getTitle()).isEqualTo("Track 7");
        assertThat(link.getAddress()).isEqualTo("https://example.org/7");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void anEmptyTitleIsRefusedWhereverTheMaterialComesFrom(String empty) {
        String reason = "The title of a supporting material is empty";
        assertRefused(() -> SupportMaterial.text(run, empty, "Once upon a time...", 1), reason);
        assertRefused(() -> SupportMaterial.link(run, SupportKind.AUDIO, empty, "https://example.org", 1), reason);
        assertRefused(() -> SupportMaterial.missing(run, SupportKind.AUDIO, empty), reason);
    }

    @Test
    void aFlagWithoutItsTargetIsRefused() {
        assertRefused(() -> Flag.onTask(null, "g1", "boots", 1L, "CODE", NOW), "A flag has no task");
        assertRefused(() -> Flag.onExercise(null, "boots", 1L, "CODE", NOW), "A flag has no exercise");
    }

    private static void assertRefused(ThrowingCallable making, String reason) {
        assertThatThrownBy(making).isInstanceOf(IllegalArgumentException.class).hasMessage(reason);
    }

    private ExerciseSupportMaterial link(Long exerciseId, Long supportMaterialId) {
        Exercise exercise = new Exercise(run, 1L, null, null, 3, "CODE");
        SupportMaterial text = SupportMaterial.text(run, null, "Once upon a time...", 5);
        ReflectionTestUtils.setField(exercise, "id", exerciseId);
        ReflectionTestUtils.setField(text, "id", supportMaterialId);
        return new ExerciseSupportMaterial(exercise, text);
    }

    // The library calls this method after a link is written or read.
    private static ExerciseSupportMaterial saved(ExerciseSupportMaterial link) {
        link.remember();
        return link;
    }

    private ExerciseScale scaleOf(Long exerciseId, Long scaleId) {
        Exercise exercise = new Exercise(run, 1L, null, null, 3, "CODE");
        ReflectionTestUtils.setField(exercise, "id", exerciseId);
        return new ExerciseScale(exercise, scaleId);
    }

    private static ExerciseScale saved(ExerciseScale link) {
        link.remember();
        return link;
    }

    @Test
    void onlyAPendingFlagIsConfirmedAndACorrectedOneIsNotCorrectedAgain() {
        Instant moment = NOW.plusSeconds(60);
        Flag confirmed =
                Flag.onExercise(new Exercise(run, 1L, null, null, 3, "CODE"), "scarf", 1L, "FFFFFFFFFF", moment);
        confirmed.confirm(moment);
        Flag corrected = Flag.onExercise(new Exercise(run, 1L, null, null, 3, "CODE"), null, 1L, "FFFFFFFFFF", moment);
        corrected.correct("boots", moment);

        assertThatIllegalStateException().isThrownBy(() -> confirmed.confirm(moment));
        assertThatIllegalStateException().isThrownBy(() -> corrected.confirm(moment));
        assertThatIllegalStateException().isThrownBy(() -> corrected.correct("belt", moment));
        assertThat(corrected.getOriginalValue()).isEqualTo("boots");
    }

    @Test
    void anExcludedExerciseIsNotExcludedAgain() {
        Exercise exercise = new Exercise(run, 1L, null, null, 3, "CODE");
        exercise.exclude(NOW);

        assertThatIllegalStateException().isThrownBy(() -> exercise.exclude(NOW.plusSeconds(60)));
        assertThat(exercise.getExcludedAt()).isEqualTo(NOW);
    }
}
