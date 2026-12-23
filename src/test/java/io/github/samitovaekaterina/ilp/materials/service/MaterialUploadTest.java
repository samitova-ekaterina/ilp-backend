package io.github.samitovaekaterina.ilp.materials.service;

import static io.github.samitovaekaterina.ilp.materials.TestMaterials.ID_OF_B1;
import static io.github.samitovaekaterina.ilp.materials.TestMaterials.ID_OF_ENGLISH;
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
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

class MaterialUploadTest {

    private static final long ANNA = 5;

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
        assertThat(saved.getOwnerUserId()).isEqualTo(ANNA);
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
                        saved.getPublicCode(), "Unit 5", "B1", "en", "processing", lesson.length, 2, NOW));
        assertThat(workingFolder).isEmptyDirectory();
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
    void everyFaultOfTheFormIsNamedInOneAnswerAndNothingIsKept() {
        assertFaults(
                new NewMaterial(null, null, null, false),
                new Violation("file", "missing"),
                new Violation("level", "not-blank"),
                new Violation("studyLanguage", "not-blank"),
                new Violation("rightsConfirmed", "assert-true"));
    }

    @Test
    void aFileWithoutAnyContentIsNamedAsEmpty() {
        assertFaults(form("Unit 5.pdf", new byte[0]), new Violation("file", "empty"));
    }

    @Test
    void aFileWhoseNameLeavesNothingForTheMaterialIsNamedAsNotFilledIn() {
        assertFaults(form(" .pdf", lesson), new Violation("file", "not-blank"));
    }

    @ParameterizedTest
    @CsvSource({"B7, en, level", "b1, en, level", "'B1\0', en, level", "B1, fr, studyLanguage", "B1, EN, studyLanguage"
    })
    void aWordThatIsNotInItsListIsNamedAsUnknown(String level, String language, String field) {
        assertFaults(
                new NewMaterial(new UploadedFile("Unit 5.pdf", new ByteArrayResource(lesson)), level, language, true),
                new Violation(field, "unknown"));
    }

    @ParameterizedTest
    @CsvSource({"' ', en, level", "B1, '', studyLanguage"})
    void aWordOfSpacesOnlyIsNamedAsNotFilledIn(String level, String language, String field) {
        assertFaults(
                new NewMaterial(new UploadedFile("Unit 5.pdf", new ByteArrayResource(lesson)), level, language, true),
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
                        new UploadedFile("Unit 5.pdf", new ByteArrayResource("no pdf".getBytes())), "B1", "en", false),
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
        Resource gone = new FileSystemResource(folder.resolve("gone.pdf"));

        assertThatThrownBy(() -> upload.upload(ANNA, form(broken))).isInstanceOf(UncheckedIOException.class);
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
        assertThatThrownBy(() -> upload.upload(ANNA, form))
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
        return new NewMaterial(new UploadedFile(fileName, new ByteArrayResource(content)), "B1", "en", true);
    }

    private static NewMaterial form(Resource content) {
        return new NewMaterial(new UploadedFile("Unit 5.pdf", content), "B1", "en", true);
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
