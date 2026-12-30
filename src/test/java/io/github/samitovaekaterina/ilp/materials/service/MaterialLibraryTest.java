package io.github.samitovaekaterina.ilp.materials.service;

import static io.github.samitovaekaterina.ilp.materials.TestLibrary.CODE;
import static io.github.samitovaekaterina.ilp.materials.TestLibrary.UPLOADED;
import static io.github.samitovaekaterina.ilp.materials.TestLibrary.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.materials.TestLibrary;
import io.github.samitovaekaterina.ilp.materials.model.ParsingOutcome;
import io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class MaterialLibraryTest {

    private static final long ANNA = TestLibrary.OWNER;

    private static final long BORIS = 6;

    private final TestLibrary rows = new TestLibrary();

    private final MaterialLibrary library = rows.library();

    @Test
    void aMaterialIsGivenWithEveryFieldOfItsRow() {
        rows.rows.put(CODE, row(ProcessingStatus.PARSED, false, ParsingOutcome.COMPLETED, 31L));

        assertThat(library.ownMaterial(ANNA, CODE))
                .isEqualTo(
                        new OwnMaterial(CODE, "Unit 5", "B1", "en", "self", "parsed", null, null, 2048, 7, UPLOADED));
    }

    @Test
    void aMaterialOutsideACourseIsForTheLearnersOfItsOwner() {
        rows.rows.put(CODE, row(ProcessingStatus.PARSED, false, ParsingOutcome.COMPLETED, null));

        assertThat(library.ownMaterial(ANNA, CODE).audience()).isEqualTo("students");
    }

    @ParameterizedTest
    @CsvSource({"false, queued", "true, parsing"})
    void aMaterialThatIsProcessedSaysWhetherItsParsingHasBegun(boolean isBeingParsed, String state) {
        // An earlier run that failed changes nothing: only a material that was not parsed tells an outcome.
        rows.rows.put(CODE, row(ProcessingStatus.PROCESSING, isBeingParsed, ParsingOutcome.FAILED, null));

        OwnMaterial material = library.ownMaterial(ANNA, CODE);

        assertThat(material.status()).isEqualTo("processing");
        assertThat(material.state()).isEqualTo(state);
        assertThat(material.outcome()).isNull();
        assertThat(library.secondsUntilTheNextReading(material)).contains(TestLibrary.PAUSE);
    }

    @ParameterizedTest
    @CsvSource({"TIMED_OUT, timed_out", "FAILED, failed"})
    void aMaterialThatWasNotParsedTellsHowItsLastRunEnded(ParsingOutcome lastOutcome, String word) {
        rows.rows.put(CODE, row(ProcessingStatus.NOT_PARSED, false, lastOutcome, null));

        OwnMaterial material = library.ownMaterial(ANNA, CODE);

        assertThat(material.status()).isEqualTo("not_parsed");
        assertThat(material.state()).isNull();
        assertThat(material.outcome()).isEqualTo(word);
        assertThat(library.secondsUntilTheNextReading(material)).isEmpty();
    }

    @Test
    void aMaterialThatWasNotParsedAndHasNoRunTellsNoOutcome() {
        rows.rows.put(CODE, row(ProcessingStatus.NOT_PARSED, false, null, null));

        assertThat(library.ownMaterial(ANNA, CODE).outcome()).isNull();
    }

    @ParameterizedTest
    @EnumSource(
            value = ParsingOutcome.class,
            names = {"COMPLETED", "TEXT_NOT_EXTRACTED"})
    void aMaterialThatWasNotParsedTellsNoOutcomeThatDoesNotFitItsStatus(ParsingOutcome lastOutcome) {
        // Such a pair is a fault of the data: the answer keeps to the two words its description names.
        rows.rows.put(CODE, row(ProcessingStatus.NOT_PARSED, false, lastOutcome, null));

        assertThat(library.ownMaterial(ANNA, CODE).outcome()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"PARSED, COMPLETED", "TEXT_NOT_EXTRACTED, TEXT_NOT_EXTRACTED"})
    void aMaterialWhoseProcessingHasEndedOtherwiseTellsNeitherAStateNorAnOutcome(
            ProcessingStatus status, ParsingOutcome lastOutcome) {
        // A run that still goes is only possible by a fault of the data: the status decides.
        rows.rows.put(CODE, row(status, true, lastOutcome, null));

        OwnMaterial material = library.ownMaterial(ANNA, CODE);

        assertThat(material.state()).isNull();
        assertThat(material.outcome()).isNull();
        assertThat(library.secondsUntilTheNextReading(material)).isEmpty();
    }

    @Test
    void aMaterialOfAnotherUserIsRefusedAsAMissingOneAndTheAttemptIsLogged() {
        rows.rows.put(CODE, row(ProcessingStatus.PARSED, false, ParsingOutcome.COMPLETED, null));

        try (CapturedLog log = CapturedLog.of(MaterialLibrary.class)) {
            RefusalException refusal =
                    catchThrowableOfType(RefusalException.class, () -> library.ownMaterial(BORIS, CODE));

            assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.MATERIAL_NOT_FOUND);
            assertThat(log.lines()).containsExactly("WARN material-access refused: auth.forbidden, user " + BORIS);
            assertThat(log.everything()).doesNotContain(CODE).doesNotContain("Unit 5");
        }
    }

    @Test
    void aMaterialThatNobodyHasIsRefusedTheSameWayAndNothingIsLogged() {
        try (CapturedLog log = CapturedLog.of(MaterialLibrary.class)) {
            RefusalException refusal =
                    catchThrowableOfType(RefusalException.class, () -> library.ownMaterial(ANNA, CODE));

            assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.MATERIAL_NOT_FOUND);
            assertThat(log.lines()).isEmpty();
        }
        // The same work before both answers: the row and then the question about another owner.
        assertThat(rows.questions).containsExactly("row " + CODE, "another owner " + CODE);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"", "K7WQM2XR9", "K7WQM2XR9AB", "k7wqm2xr9a", "K7WQM2XR9O", "K7WQM\u00002XR9", " K7WQM2XR9A"})
    void aValueThatCannotBeACodeIsRefusedAsAMissingMaterialWithoutAQuestionToTheDatabase(String value) {
        RefusalException refusal = catchThrowableOfType(RefusalException.class, () -> library.ownMaterial(ANNA, value));

        assertThat(refusal.getErrorCode()).isEqualTo(ErrorCode.MATERIAL_NOT_FOUND);
        assertThat(rows.questions).isEmpty();
    }
}
