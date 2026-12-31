package io.github.samitovaekaterina.ilp.materials.service;

import static io.github.samitovaekaterina.ilp.materials.TestMaterials.ID_OF_A1;
import static io.github.samitovaekaterina.ilp.materials.TestMaterials.ID_OF_B1;
import static io.github.samitovaekaterina.ilp.materials.TestMaterials.ID_OF_ENGLISH;
import static io.github.samitovaekaterina.ilp.materials.TestMaterials.ID_OF_RUSSIAN;
import static io.github.samitovaekaterina.ilp.materials.TestMaterials.NOW;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.nothing;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pagesWithText;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.pdf;
import static io.github.samitovaekaterina.ilp.materials.pdf.TestPdfs.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.groups.TestGroups;
import io.github.samitovaekaterina.ilp.groups.model.Course;
import io.github.samitovaekaterina.ilp.groups.model.DecisionMode;
import io.github.samitovaekaterina.ilp.groups.model.LearningLink;
import io.github.samitovaekaterina.ilp.groups.model.LinkKind;
import io.github.samitovaekaterina.ilp.materials.TestMaterials;
import io.github.samitovaekaterina.ilp.materials.model.Material;
import io.github.samitovaekaterina.ilp.materials.model.MaterialFile;
import io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus;
import io.github.samitovaekaterina.ilp.storage.service.StorageException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.TransactionSystemException;

class MaterialUploadTest {

    private static final long ID_OF_ANNA = 5;

    private static final SignedInUser ANNA =
            new SignedInUser(ID_OF_ANNA, "anna@example.com", Set.of(Role.LEARNER, Role.TEACHER));

    private static final Map<String, Long> IDS =
            Map.of("en", ID_OF_ENGLISH, "ru", ID_OF_RUSSIAN, "A1", ID_OF_A1, "B1", ID_OF_B1);

    private static final RuntimeException REFUSED_BY_THE_DATABASE = new IllegalStateException("The row is refused");

    private TestMaterials materials;

    private MaterialUpload upload;

    @TempDir
    private Path folder;

    private byte[] lesson;

    private Path workingFolder;

    @BeforeEach
    void aLessonOfTwoPages() throws IOException {
        lesson = Files.readAllBytes(pdf(folder, text("Lesson"), nothing()));
        // The folder is not there yet, as after the system has cleaned its temporary files.
        workingFolder = folder.resolve("work/uploads");
        materials = new TestMaterials(workingFolder);
        upload = materials.materialUpload();
    }

    @Test
    void aFileBecomesAMaterialOfTheUserThatWaitsForParsing() {
        OwnMaterial answer = upload.upload(ANNA, form("Unit 5.pdf", lesson));

        Material saved = materials.savedMaterials.getFirst();
        String key = materials.storedFiles.keySet().iterator().next();
        assertThat(saved.getOwnerUserId()).isEqualTo(ID_OF_ANNA);
        assertThat(saved.getName()).isEqualTo("Unit 5");
        assertThat(saved.getFile()).isEqualTo(new MaterialFile(key, lesson.length, 2, true));
        assertThat(saved.getCefrLevelId()).isEqualTo(ID_OF_B1);
        assertThat(saved.getStudyLanguageId()).isEqualTo(ID_OF_ENGLISH);
        assertThat(saved.getProcessingStatus()).isEqualTo(ProcessingStatus.PROCESSING);
        assertThat(saved.getUploadedAt()).isEqualTo(NOW);
        assertThat(saved.getRightsConfirmedAt()).isEqualTo(NOW);
        assertThat(saved.getCourseId()).isNull();
        assertThat(materials.storedFiles.get(key)).isEqualTo(lesson);
        assertThat(answer)
                .isEqualTo(new OwnMaterial(
                        saved.getPublicCode(),
                        "Unit 5",
                        "B1",
                        "en",
                        "students",
                        "processing",
                        "queued",
                        null,
                        lesson.length,
                        2,
                        NOW));
        assertThat(workingFolder).isEmptyDirectory();
    }

    // Both languages with both levels: a choice that always gives the first or the last one of a list fails.
    @ParameterizedTest
    @CsvSource({"self, en, A1", "self, ru, B1", "students, en, B1", "students, ru, A1"})
    void theMaterialGetsTheLanguageAndTheLevelTheUserChose(String audience, String language, String level) {
        OwnMaterial answer = upload.upload(ANNA, formFor(audience, language, level));

        Material saved = materials.savedMaterials.getFirst();
        assertThat(saved.getStudyLanguageId()).isEqualTo(IDS.get(language));
        assertThat(saved.getCefrLevelId()).isEqualTo(IDS.get(level));
        assertThat(answer.studyLanguage()).isEqualTo(language);
        assertThat(answer.level()).isEqualTo(level);
    }

    @Test
    void theApplicationIsToldTheNumberOfTheNewMaterial() {
        upload.upload(ANNA, form("Unit 5.pdf", lesson));

        assertThat(materials.events)
                .containsExactly(
                        new MaterialUploaded(materials.savedMaterials.getFirst().getId()));
    }

    @Test
    void theFileIsStoredBeforeTheRowIsMade() {
        upload.upload(ANNA, form("Unit 5.pdf", lesson));

        assertThat(materials.steps).containsExactly("a file is stored", "the time is read");
    }

    @Test
    void theSameFileSentTwiceBecomesTwoMaterials() {
        OwnMaterial first = upload.upload(ANNA, form("Unit 5.pdf", lesson));
        OwnMaterial second = upload.upload(ANNA, form("Unit 5.pdf", lesson));

        assertThat(first.id()).isNotEqualTo(second.id());
        assertThat(materials.storedFiles).hasSize(2);
    }

    @Test
    void theFirstMaterialForOneselfOpensAnOwnCourseWithALinkWithoutATeacher() {
        try (CapturedLog log = CapturedLog.of(MaterialUpload.class)) {
            OwnMaterial answer = upload.upload(ANNA, formFor("self"));

            Course course = materials.groups.savedCourses.getFirst();
            LearningLink link = materials.groups.savedLinks.getFirst();
            assertThat(course.getName()).isEqualTo("English");
            assertThat(course.getOwnerUserId()).isEqualTo(ID_OF_ANNA);
            assertThat(course.getCreatedAt()).isEqualTo(materials.groups.clock.instant());
            assertThat(link.getKind()).isEqualTo(LinkKind.SELF_DIRECTED);
            assertThat(link.getLearnerUserId()).isEqualTo(ID_OF_ANNA);
            assertThat(link.getTeacherUserId()).isNull();
            assertThat(link.getCourseId()).isEqualTo(course.getId());
            assertThat(link.getStudyLanguageId()).isEqualTo(ID_OF_ENGLISH);
            assertThat(link.getStartedAt()).isEqualTo(course.getCreatedAt());
            assertThat(link.getEndedAt()).isNull();
            assertThat(link.getPublicCode()).hasSize(10);
            assertThat(List.of(
                            link.getLevelDecisionMode(), link.getAdaptationDecisionMode(), link.getQueueDecisionMode()))
                    .containsOnly(DecisionMode.SYSTEM);
            assertThat(materials.savedMaterials.getFirst().getCourseId()).isEqualTo(course.getId());
            assertThat(answer.audience()).isEqualTo("self");
            assertThat(log.lines()).containsExactly("INFO material-upload: user 5", "INFO course-create: user 5");
        }
    }

    @Test
    void theMomentOfTheMaterialIsReadAfterTheCourseIsOpened() {
        // The opening may wait for another upload of the same user.
        materials.groups.clock.onEachReading(() -> materials.steps.add("the course is opened"));

        upload.upload(ANNA, formFor("self"));

        assertThat(materials.steps).containsExactly("a file is stored", "the course is opened", "the time is read");
    }

    @Test
    void aCopyThatCannotBeDeletedDoesNotTurnASavedMaterialIntoAFailure() {
        materials.atTheStoring = this::putAFolderInPlaceOfTheCopy;

        try (CapturedLog log = CapturedLog.of(TemporaryCopy.class)) {
            upload.upload(ANNA, formFor("students"));

            assertThat(log.lines()).containsExactly("WARN A temporary copy of an uploaded file was not deleted");
        }
        assertThat(materials.savedMaterials).hasSize(1);
        assertThat(materials.storedFiles).hasSize(1);
    }

    // A folder with something in it is not deleted, whatever the system.
    private void putAFolderInPlaceOfTheCopy(Path copy) {
        try {
            Files.delete(copy);
            Files.createDirectories(copy.resolve("something"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void theNextMaterialForOneselfInTheLanguageGoesIntoTheSameCourse() {
        upload.upload(ANNA, formFor("self"));

        try (CapturedLog log = CapturedLog.of(MaterialUpload.class)) {
            upload.upload(ANNA, formFor("self"));

            assertThat(log.lines()).containsExactly("INFO material-upload: user 5");
        }
        assertThat(materials.groups.savedCourses).hasSize(1);
        assertThat(materials.groups.savedLinks).hasSize(1);
        assertThat(materials.savedMaterials)
                .extracting(Material::getCourseId)
                .containsExactly(
                        materials.groups.savedCourses.getFirst().getId(),
                        materials.groups.savedCourses.getFirst().getId());
    }

    @Test
    void aMaterialForOneselfGoesIntoTheCourseOfItsLanguageWhateverItsLevel() {
        upload.upload(ANNA, formFor("self", "ru", "A1"));
        upload.upload(ANNA, formFor("self", "en", "B1"));
        upload.upload(ANNA, formFor("self", "ru", "B1"));

        assertThat(materials.groups.savedCourses).extracting(Course::getName).containsExactly("Russian", "English");
        assertThat(materials.groups.savedLinks)
                .extracting(LearningLink::getStudyLanguageId)
                .containsExactly(ID_OF_RUSSIAN, ID_OF_ENGLISH);
        Long russian = materials.groups.savedCourses.getFirst().getId();
        Long english = materials.groups.savedCourses.getLast().getId();
        assertThat(materials.savedMaterials)
                .extracting(Material::getCourseId)
                .containsExactly(russian, english, russian);
    }

    @Test
    void aCourseOfAnotherLearnerInAnotherLanguageOrOfAnEndedLinkIsNotTaken() {
        materials.groups.selfDirectedLinkOf(ID_OF_ANNA + 1, ID_OF_ENGLISH, "AAAAAAAAAA", null);
        materials.groups.selfDirectedLinkOf(ID_OF_ANNA, ID_OF_ENGLISH + 1, "BBBBBBBBBB", null);
        materials.groups.selfDirectedLinkOf(ID_OF_ANNA, ID_OF_ENGLISH, "CCCCCCCCCC", NOW);

        upload.upload(ANNA, formFor("self"));

        assertThat(materials.savedMaterials.getFirst().getCourseId())
                .isEqualTo(materials.groups.savedCourses.getFirst().getId());
    }

    @Test
    void aFormThatDoesNotSayWhomTheMaterialIsForMeansTheUserAlone() {
        assertThat(upload.upload(ANNA, formFor(null)).audience()).isEqualTo("self");
    }

    @ParameterizedTest
    @CsvSource({"students, LEARNER", "self, TEACHER", ", TEACHER"})
    void anAudienceTheRolesDoNotAllowIsRefusedBeforeTheFileIsLookedAt(String audience, Role onlyRole) {
        SignedInUser user = new SignedInUser(ID_OF_ANNA, "anna@example.com", Set.of(onlyRole));
        NewMaterial form = new NewMaterial(
                new UploadedFile("Unit 5.pdf", new ByteArrayResource("no pdf".getBytes())), "B1", "en", audience, true);

        assertRefused(user, form, ErrorCode.FORBIDDEN);
        assertNothingIsKept();
    }

    @ParameterizedTest
    @CsvSource({"students, TEACHER", "self, LEARNER"})
    void oneRoleIsEnoughForItsAudience(String audience, Role onlyRole) {
        SignedInUser user = new SignedInUser(ID_OF_ANNA, "anna@example.com", Set.of(onlyRole));

        assertThat(upload.upload(user, formFor(audience)).audience()).isEqualTo(audience);
    }

    @Test
    void whenAnotherRequestOpensTheCourseFirstTheSameFileGoesIntoThatCourse() {
        materials.groups.otherRequestsOpenTheOwnCourse = 1;

        try (CapturedLog log = CapturedLog.of(MaterialUpload.class)) {
            upload.upload(ANNA, formFor("self"));

            // The other request writes the event: this one has created no course that stays.
            assertThat(log.lines()).containsExactly("INFO material-upload: user 5");
        }
        assertThat(materials.savedMaterials).hasSize(1);
        assertThat(materials.savedMaterials.getFirst().getCourseId()).isEqualTo(1000L);
        assertThat(materials.storedFiles).hasSize(1);
    }

    @Test
    void theOperationIsRepeatedOnceAndNotWithoutEnd() {
        materials.groups.otherRequestsOpenTheOwnCourse = 2;

        assertThatThrownBy(() -> upload.upload(ANNA, formFor("self")))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(materials.groups.otherRequestsOpenTheOwnCourse).isZero();
        assertNothingIsKept();
    }

    @Test
    void aRefusalOfAnotherRuleOfTheDatabaseIsNotRepeated() {
        materials.theRowIsRefusedWith = TestGroups.refusedBy("uq_material__public_code");

        assertThatThrownBy(() -> upload.upload(ANNA, formFor("students"))).isSameAs(materials.theRowIsRefusedWith);

        assertThat(materials.steps).containsExactly("a file is stored", "the time is read", "a file is deleted");
        assertNothingIsKept();
    }

    @Test
    void everyFaultOfTheFormIsNamedInOneAnswerAndNothingIsKept() {
        assertFaults(
                new NewMaterial(null, null, null, "friends", false),
                new Violation("file", "missing"),
                new Violation("level", "not-blank"),
                new Violation("studyLanguage", "not-blank"),
                new Violation("audience", "unknown"),
                new Violation("rightsConfirmed", "assert-true"));
    }

    @Test
    void aFileWithoutAnyContentIsNamedAsEmpty() {
        assertFaults(form("Unit 5.pdf", new byte[0]), new Violation("file", "empty"));
    }

    @Test
    void aFileWhoseNameLeavesNothingForTheMaterialIsNamedAsNotFilledIn() {
        assertFaults(form(" .pdf", lesson), new Violation("file", "not-blank"));
        assertFaults(form(".pdf\u00A0", lesson), new Violation("file", "not-blank"));
    }

    @ParameterizedTest
    @CsvSource({"B7, en, level", "b1, en, level", "'B1\0', en, level", "B1, fr, studyLanguage", "B1, EN, studyLanguage"
    })
    void aWordThatIsNotInItsListIsNamedAsUnknown(String level, String language, String field) {
        assertFaults(
                new NewMaterial(
                        new UploadedFile("Unit 5.pdf", new ByteArrayResource(lesson)), level, language, "self", true),
                new Violation(field, "unknown"));
    }

    @ParameterizedTest
    @CsvSource({"' ', en, level", "B1, '', studyLanguage"})
    void aWordOfSpacesOnlyIsNamedAsNotFilledIn(String level, String language, String field) {
        assertFaults(
                new NewMaterial(
                        new UploadedFile("Unit 5.pdf", new ByteArrayResource(lesson)), level, language, "self", true),
                new Violation(field, "not-blank"));
    }

    @Test
    void aFileThatCannotBecomeAMaterialIsRefusedByItsNameAndNothingIsKept() throws IOException {
        byte[] long31 = Files.readAllBytes(pdf(folder, pagesWithText(TestMaterials.MOST_PAGES + 1)));

        assertRefused(form("Unit 5.pdf", long31), ErrorCode.TOO_MANY_PAGES);
        assertRefused(form("Unit 5.pdf", "Just a text.".getBytes()), ErrorCode.UNREADABLE_FILE);
        assertRefused(form("Unit 5.pdf", new byte[TestMaterials.LARGEST_FILE + 1]), ErrorCode.FILE_TOO_LARGE);
        assertNothingIsKept();
    }

    @Test
    void theFormIsCheckedBeforeTheFile() {
        assertFaults(
                new NewMaterial(
                        new UploadedFile("Unit 5.pdf", new ByteArrayResource("no pdf".getBytes())),
                        "B1",
                        "en",
                        "self",
                        false),
                new Violation("rightsConfirmed", "assert-true"));
    }

    @Test
    void aFailureOfTheStorageLeavesNoRow() {
        materials.theStorageTakesNothing = true;

        assertThatThrownBy(() -> upload.upload(ANNA, form("Unit 5.pdf", lesson)))
                .isInstanceOf(StorageException.class);
        assertNothingIsKept();
    }

    @Test
    void whenTheRowIsNotSavedTheStoredFileIsDeleted() {
        materials.theRowIsRefusedWith = REFUSED_BY_THE_DATABASE;

        try (CapturedLog log = CapturedLog.of(MaterialUpload.class)) {
            assertThatThrownBy(() -> upload.upload(ANNA, form("Unit 5.pdf", lesson)))
                    .isSameAs(REFUSED_BY_THE_DATABASE);

            assertThat(materials.steps).containsExactly("a file is stored", "the time is read", "a file is deleted");
            assertThat(log.lines()).isEmpty();
        }
        assertNothingIsKept();
    }

    @Test
    void whenTheEndOfTheOperationIsNotConfirmedTheFileStaysAndIsWrittenDown() {
        // The row may be in the database: the connection was lost after the order to keep it.
        materials.theEndFailsWith = new TransactionSystemException("No answer");

        try (CapturedLog log = CapturedLog.of(MaterialUpload.class)) {
            assertThatThrownBy(() -> upload.upload(ANNA, form("Unit 5.pdf", lesson)))
                    .isSameAs(materials.theEndFailsWith);

            String key = materials.storedFiles.keySet().iterator().next();
            assertThat(log.lines()).containsExactly("ERROR possible-orphan-file failed: file.path " + key);
        }
        assertThat(materials.savedMaterials)
                .singleElement()
                .satisfies(saved -> assertThat(materials.storedFiles)
                        .containsOnlyKeys(saved.getFile().location()));
        assertThat(filesInWork()).isEmpty();
    }

    @Test
    void whenTheDatabaseRefusesTheRowAtTheEndOfTheOperationTheFileIsDeleted() {
        materials.theEndFailsWith = new DataIntegrityViolationException("refused");

        assertThatThrownBy(() -> upload.upload(ANNA, form("Unit 5.pdf", lesson)))
                .isSameAs(materials.theEndFailsWith);

        assertThat(materials.savedMaterials).isEmpty();
        assertThat(materials.storedFiles).isEmpty();
    }

    @Test
    void whenTheRepeatedOperationFailsBeforeItsEndTheFileIsDeleted() {
        // The first attempt has written everything and is refused at its end; the second one does not get so far.
        materials.theEndFailsWith = TestGroups.refusedBy("uq_learning_link__open_self_directed");
        materials.atTheEnd = () -> materials.theRowIsRefusedWith = REFUSED_BY_THE_DATABASE;

        assertThatThrownBy(() -> upload.upload(ANNA, formFor("self"))).isSameAs(REFUSED_BY_THE_DATABASE);

        assertThat(materials.storedFiles).isEmpty();
    }

    // The database may refuse the row itself or the whole operation at its end.
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aFailedUploadTakesBackOnlyWhatItHasWritten(boolean isRefusedAtTheEnd) {
        RuntimeException refusal = new DataIntegrityViolationException("refused");
        upload.upload(ANNA, formFor("students"));
        if (isRefusedAtTheEnd) {
            materials.theEndFailsWith = refusal;
        } else {
            materials.theRowIsRefusedWith = refusal;
        }

        assertThatThrownBy(() -> upload.upload(ANNA, formFor("self"))).isSameAs(refusal);

        assertThat(materials.savedMaterials).extracting(Material::getCourseId).containsOnlyNulls();
        assertThat(materials.storedFiles).hasSize(1);
        assertThat(materials.groups.savedLinks).isEmpty();

        materials.theEndFailsWith = null;
        materials.theRowIsRefusedWith = null;
        upload.upload(ANNA, formFor("self"));

        // The course of the failed upload is not there, so the next one opens its own.
        assertThat(materials.savedMaterials.getLast().getCourseId())
                .isEqualTo(materials.groups.savedCourses.getLast().getId())
                .isNotEqualTo(materials.groups.savedCourses.getFirst().getId());
    }

    @Test
    void theCourseOfAnotherRequestStaysWhenThisUploadFails() {
        materials.groups.otherRequestsOpenTheOwnCourse = 1;
        materials.theRowIsRefusedWith = REFUSED_BY_THE_DATABASE;

        assertThatThrownBy(() -> upload.upload(ANNA, formFor("self"))).isSameAs(REFUSED_BY_THE_DATABASE);

        assertThat(materials.groups.savedLinks)
                .extracting(LearningLink::getCourseId)
                .containsExactly(1000L);
        assertNothingIsKept();
    }

    @Test
    void aFileThatCannotBeDeletedIsWrittenDownWithItsKeyAndTheFirstFailureIsAnswered() {
        materials.theRowIsRefusedWith = REFUSED_BY_THE_DATABASE;
        materials.theStorageDeletesNothing = true;

        try (CapturedLog log = CapturedLog.of(MaterialUpload.class)) {
            assertThatThrownBy(() -> upload.upload(ANNA, form("Unit 5.pdf", lesson)))
                    .isSameAs(REFUSED_BY_THE_DATABASE);

            String key = materials.storedFiles.keySet().iterator().next();
            assertThat(log.lines()).containsExactly("ERROR orphan-file failed: file.path " + key);
            assertThat(log.fieldsOf(0))
                    .containsExactly("event.action=orphan-file", "event.outcome=failure", "file.path=" + key);
        }
        assertThat(filesInWork()).isEmpty();
    }

    @Test
    void aFileThatCannotBeReadIsAFailureOfTheServerAndLeavesNoCopy() {
        Resource broken = new ByteArrayResource(lesson) {
            @Override
            public InputStream getInputStream() throws IOException {
                throw new IOException("The connection is lost");
            }
        };
        Resource torn = new ByteArrayResource(lesson) {
            @Override
            public InputStream getInputStream() {
                return new InputStream() {
                    @Override
                    public int read() {
                        throw new UncheckedIOException(new IOException("The connection is lost"));
                    }
                };
            }
        };
        Resource gone = new FileSystemResource(folder.resolve("gone.pdf"));

        assertThatThrownBy(() -> upload.upload(ANNA, form(broken))).isInstanceOf(UncheckedIOException.class);
        assertThatThrownBy(() -> upload.upload(ANNA, form(torn))).isInstanceOf(UncheckedIOException.class);
        assertThatThrownBy(() -> upload.upload(ANNA, form(gone))).isInstanceOf(UncheckedIOException.class);
        assertNothingIsKept();
    }

    private void assertFaults(NewMaterial form, Violation... faults) {
        InvalidInputException refusal =
                catchThrowableOfType(InvalidInputException.class, () -> upload.upload(ANNA, form));

        assertThat(refusal.getViolations()).containsExactly(faults);
        assertNothingIsKept();
    }

    private void assertRefused(NewMaterial form, ErrorCode reason) {
        assertRefused(ANNA, form, reason);
    }

    private void assertRefused(SignedInUser user, NewMaterial form, ErrorCode reason) {
        assertThatThrownBy(() -> upload.upload(user, form))
                .isInstanceOfSatisfying(
                        RefusalException.class,
                        refusal -> assertThat(refusal.getErrorCode()).isEqualTo(reason));
    }

    private void assertNothingIsKept() {
        assertThat(materials.savedMaterials).isEmpty();
        assertThat(materials.storedFiles).isEmpty();
        assertThat(materials.events).isEmpty();
        assertThat(filesInWork()).isEmpty();
    }

    private static NewMaterial form(String fileName, byte[] content) {
        return new NewMaterial(
                new UploadedFile(fileName, new ByteArrayResource(content)), "B1", "en", "students", true);
    }

    private NewMaterial formFor(String audience) {
        return formFor(audience, "en", "B1");
    }

    private NewMaterial formFor(String audience, String language, String level) {
        return new NewMaterial(
                new UploadedFile("Unit 5.pdf", new ByteArrayResource(lesson)), level, language, audience, true);
    }

    private static NewMaterial form(Resource content) {
        return new NewMaterial(new UploadedFile("Unit 5.pdf", content), "B1", "en", "students", true);
    }

    // A form refused before the file is looked at makes no folder at all.
    private List<Path> filesInWork() {
        if (Files.notExists(workingFolder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(workingFolder)) {
            return files.toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
