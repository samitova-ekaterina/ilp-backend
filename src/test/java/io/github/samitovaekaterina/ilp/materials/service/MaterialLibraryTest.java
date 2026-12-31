package io.github.samitovaekaterina.ilp.materials.service;

import static io.github.samitovaekaterina.ilp.materials.TestLibrary.CODE;
import static io.github.samitovaekaterina.ilp.materials.TestLibrary.UPLOADED;
import static io.github.samitovaekaterina.ilp.materials.TestLibrary.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.materials.TestLibrary;
import io.github.samitovaekaterina.ilp.materials.model.LevelCount;
import io.github.samitovaekaterina.ilp.materials.model.MaterialRow;
import io.github.samitovaekaterina.ilp.materials.model.ParsingOutcome;
import io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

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

    @Test
    void aPageIsGivenWithEveryFieldOfItsRowsAndTheNumberOfAllMaterials() {
        rows.before = 40;
        rows.page.add(listed("Unit 5", ProcessingStatus.PARSED, false, ParsingOutcome.COMPLETED, 6, 2, 4, false));
        rows.page.add(listed("Unit 6", ProcessingStatus.PROCESSING, true, ParsingOutcome.FAILED, 0, 0, 0, false));
        rows.page.add(listed("Unit 7", ProcessingStatus.NOT_PARSED, false, ParsingOutcome.TIMED_OUT, 0, 0, 0, true));

        // The order of the page is not the one of the request: the rows are asked for by the level alone.
        Page<LibraryMaterial> page =
                library.ownMaterials(ANNA, new LibraryQuery(null, null), PageRequest.of(2, 20, Sort.by("name")));

        assertThat(page.getContent())
                .containsExactly(
                        new LibraryMaterial(CODE, "Unit 5", "B1", "parsed", null, null, 6, 2, 4, false),
                        new LibraryMaterial(CODE, "Unit 6", "B1", "processing", "parsing", null, 0, 0, 0, false),
                        new LibraryMaterial(CODE, "Unit 7", "B1", "not_parsed", null, "timed_out", 0, 0, 0, true));
        assertThat(page.getTotalElements()).isEqualTo(43);
        assertThat(page.getNumber()).isEqualTo(2);
        assertThat(page.getSize()).isEqualTo(20);
        assertThat(page.getSort().isSorted()).isFalse();
        // The number first: the rows of a page after the last one are not asked for.
        assertThat(rows.questions)
                .containsExactly(
                        "number in a course outside a course",
                        "rows in a course outside a course up, page 2 of 20, sorted false");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "students | level,asc  | ' outside a course' | up",
                "self     | level,asc  | ' in a course'      | up",
                "students | level,desc | ' outside a course' | down",
                "self     | level,desc | ' in a course'      | down"
            })
    void theAudienceAndTheOrderOfARequestChooseTheRowsOfAPage(String audience, String sort, String shelf, String way) {
        rows.page.add(listed("Unit 5", ProcessingStatus.PARSED, false, null, 0, 0, 0, true));

        library.ownMaterials(ANNA, new LibraryQuery(List.of(audience), List.of(sort)), PageRequest.of(0, 5));

        assertThat(rows.questions)
                .containsExactly("number" + shelf, "rows" + shelf + " " + way + ", page 0 of 5, sorted false");
    }

    @ParameterizedTest
    @CsvSource({"1, 20, 1", "1, 1, 1", "3, 1, 3", "4, 5, 20", "2147483647, 100, 0", "2147483647, 100, 5"})
    void aPageAfterTheLastOneIsEmptyAndItsRowsAreNotAskedFor(int number, int size, int materials) {
        rows.before = materials;

        Page<LibraryMaterial> page =
                library.ownMaterials(ANNA, new LibraryQuery(null, null), PageRequest.of(number, size));

        assertThat(page.getContent()).isEmpty();
        assertThat(page.getTotalElements()).isEqualTo(materials);
        assertThat(rows.questions).containsExactly("number in a course outside a course");
    }

    @Test
    void theLastPageWithARowIsAskedFor() {
        rows.before = 20;
        rows.page.add(listed("Unit 5", ProcessingStatus.PARSED, false, null, 0, 0, 0, true));

        Page<LibraryMaterial> page = library.ownMaterials(ANNA, new LibraryQuery(null, null), PageRequest.of(1, 20));

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getTotalElements()).isEqualTo(21);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            nullValues = "none",
            value = {
                "friends  | none  | audience",
                "''       | level,asc | audience",
                "self     | level | sort",
                "self     | level,DESC | sort",
                "Students | none  | audience",
                "none     | name  | sort",
                "self     | ''    | sort",
                "friends  | name  | audience sort"
            })
    void anAudienceAndAnOrderThatAreNotKnownAreRefusedTogetherBeforeAnyQuestion(
            String audience, String sort, String fields) {
        LibraryQuery query =
                new LibraryQuery(audience == null ? null : List.of(audience), sort == null ? null : List.of(sort));

        InvalidInputException refusal = catchThrowableOfType(
                InvalidInputException.class, () -> library.ownMaterials(ANNA, query, PageRequest.of(0, 20)));

        assertThat(refusal.getViolations())
                .extracting(violation -> violation.field() + " " + violation.code())
                .containsExactlyElementsOf(Arrays.stream(fields.split(" "))
                        .map(field -> field + " unknown")
                        .toList());
        assertThat(rows.questions).isEmpty();
    }

    @Test
    void anAudienceNamedTwiceIsNotKnown() {
        LibraryQuery twice = new LibraryQuery(List.of("self", "self"), null);

        InvalidInputException refusal = catchThrowableOfType(
                InvalidInputException.class, () -> library.ownMaterials(ANNA, twice, PageRequest.of(0, 20)));

        assertThat(refusal.getViolations()).containsExactly(new Violation("audience", "unknown"));
        assertThat(catchThrowableOfType(InvalidInputException.class, () -> library.ownMaterialsByLevel(ANNA, List.of()))
                        .getViolations())
                .containsExactly(new Violation("audience", "unknown"));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            nullValues = "none",
            value = {"none | ' in a course outside a course'", "students | ' outside a course'", "self | ' in a course'"
            })
    void theMaterialsOfAnAudienceAreCountedByTheLevelWithOneQuestion(String audience, String shelf) {
        rows.levels.add(new LevelCount("A1", 2));
        rows.levels.add(new LevelCount(null, 1));

        List<LevelCount> counts = library.ownMaterialsByLevel(ANNA, audience == null ? null : List.of(audience));

        assertThat(counts).containsExactly(new LevelCount("A1", 2), new LevelCount(null, 1));
        assertThat(rows.questions).containsExactly("levels" + shelf);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "friends", "SELF", " self"})
    void theCountingRefusesAnAudienceThatIsNotKnownBeforeAnyQuestion(String audience) {
        InvalidInputException refusal = catchThrowableOfType(
                InvalidInputException.class, () -> library.ownMaterialsByLevel(ANNA, List.of(audience)));

        assertThat(refusal.getViolations()).containsExactly(new Violation("audience", "unknown"));
        assertThat(rows.questions).isEmpty();
    }

    private static MaterialRow listed(
            String name,
            ProcessingStatus status,
            boolean isBeingParsed,
            ParsingOutcome lastOutcome,
            long exercises,
            long flags,
            long approved,
            boolean canBeDeleted) {
        return new MaterialRow(
                CODE,
                name,
                "B1",
                "en",
                null,
                status,
                isBeingParsed,
                lastOutcome,
                2048,
                7,
                UPLOADED,
                exercises,
                flags,
                approved,
                canBeDeleted);
    }
}
