package io.github.samitovaekaterina.ilp.materials.service;

import static io.github.samitovaekaterina.ilp.materials.TestLibrary.CODE;
import static io.github.samitovaekaterina.ilp.materials.TestLibrary.OWNER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus;
import io.github.samitovaekaterina.ilp.materials.model.ReasonCount;
import io.github.samitovaekaterina.ilp.materials.model.ShownRun;
import io.github.samitovaekaterina.ilp.materials.model.TaskNumbers;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.EnumSource.Mode;

class ParsingReportsTest {

    private final TestParsingCheck check = new TestParsingCheck();

    @Test
    void aReportHasTheNumbersOfTheRowAndOfTheShownRunAndTheReasons() {
        check.material(ProcessingStatus.PARSED, 6, 3, 2, false);
        check.run = new ShownRun(TestParsingCheck.RUN, List.of(4, 9));
        check.tasks = new TaskNumbers(24, 1, 5);
        check.ready = 4;
        check.reasons.add(new ReasonCount("multiple_answers", 2));
        check.reasons.add(new ReasonCount("key_not_matched", 1));

        assertThat(check.reports().ownReport(OWNER, CODE))
                .isEqualTo(new ParsingReport(
                        CODE,
                        "Unit 5",
                        new TaskNumbers(24, 1, 5),
                        List.of(new ReasonCount("multiple_answers", 2), new ReasonCount("key_not_matched", 1)),
                        List.of(4, 9),
                        3,
                        4,
                        6,
                        2,
                        false));
    }

    @Test
    void aMaterialThatCanBeDeletedSaysSo() {
        check.material(ProcessingStatus.PARSED, 0, 0, 0, true);

        assertThat(check.reports().ownReport(OWNER, CODE).canDelete()).isTrue();
    }

    @ParameterizedTest
    @EnumSource(mode = Mode.EXCLUDE, names = "PARSED")
    void aMaterialThatIsNotParsedHasNoReportEvenWithACompletedRun(ProcessingStatus status) {
        check.material(status, 1, 0, 0, true);

        assertThat(refusal(OWNER)).isEqualTo(ErrorCode.MATERIAL_NOT_PARSED);
    }

    // The database does not forbid such a row, and it must not end in a failure of the server.
    @Test
    void aParsedMaterialWithoutACompletedRunHasNoReport() {
        check.material(ProcessingStatus.PARSED, 0, 0, 0, true);
        check.run = null;

        assertThat(refusal(OWNER)).isEqualTo(ErrorCode.MATERIAL_NOT_PARSED);
    }

    @Test
    void aMaterialOfAnotherUserIsRefusedAsAMissingOneWhateverItsStatus() {
        check.material(ProcessingStatus.PROCESSING, 0, 0, 0, false);

        assertThat(refusal(OWNER + 1)).isEqualTo(ErrorCode.MATERIAL_NOT_FOUND);
    }

    private ErrorCode refusal(long userId) {
        ParsingReports reports = check.reports();
        return catchThrowableOfType(RefusalException.class, () -> reports.ownReport(userId, CODE))
                .getErrorCode();
    }
}
