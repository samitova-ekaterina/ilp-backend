package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.groups.service.LearningLinks;
import io.github.samitovaekaterina.ilp.materials.model.Material;
import io.github.samitovaekaterina.ilp.materials.model.MaterialFile;
import io.github.samitovaekaterina.ilp.reference.service.CefrLevelInfo;
import io.github.samitovaekaterina.ilp.reference.service.CefrLevelService;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.github.samitovaekaterina.ilp.reference.service.StudyLanguage;
import io.github.samitovaekaterina.ilp.storage.service.FileKind;
import io.github.samitovaekaterina.ilp.storage.service.FileStorage;
import io.github.samitovaekaterina.ilp.users.service.DisplayName;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Turns an uploaded file into a material: checks the form and the file, then saves the file and the row. */
@Service
public class MaterialUpload {

    public static final String MATERIAL_UPLOAD = "material-upload";

    static final String COURSE_CREATE = "course-create";
    static final String ORPHAN_FILE = "orphan-file";
    static final String POSSIBLE_ORPHAN_FILE = "possible-orphan-file";

    static final String FILE = "file";
    static final String LEVEL = "level";
    static final String STUDY_LANGUAGE = "studyLanguage";
    static final String AUDIENCE = "audience";
    static final String RIGHTS_CONFIRMED = "rightsConfirmed";

    // The names of the reasons are the ones the check of a form gives: the front end has one text for each.
    static final String MISSING = "missing";
    static final String EMPTY = "empty";
    static final String NOT_BLANK = "not-blank";
    static final String UNKNOWN = "unknown";
    static final String ASSERT_TRUE = "assert-true";

    private static final EventLog EVENTS = EventLog.of(MaterialUpload.class);

    private final CefrLevelService cefrLevelService;

    private final LanguageService languageService;

    private final UploadedFileCheck fileCheck;

    private final FileStorage storage;

    private final Materials materials;

    private final TransactionTemplate transactions;

    private final Path workingFolder;

    public MaterialUpload(
            CefrLevelService cefrLevelService,
            LanguageService languageService,
            UploadedFileCheck fileCheck,
            FileStorage storage,
            Materials materials,
            PlatformTransactionManager transactionManager,
            UploadSettings settings) {
        this.cefrLevelService = cefrLevelService;
        this.languageService = languageService;
        this.fileCheck = fileCheck;
        this.storage = storage;
        this.materials = materials;
        this.transactions = new TransactionTemplate(transactionManager);
        this.workingFolder = Path.of(settings.workingFolder());
    }

    /**
     * Saves an uploaded file as a material that waits for parsing. Refuses with every fault of the form in one answer.
     * Refuses after them an audience the roles do not allow, and then a file that cannot become a material. Leaves
     * neither a row nor a file after a refusal. Deletes a stored file whose row is surely not saved. Writes the upload,
     * a new own course and a file left without a row to the event log.
     */
    public OwnMaterial upload(SignedInUser user, NewMaterial form) {
        List<Violation> faults = new ArrayList<>();
        String name = nameOf(form.file(), faults);
        CefrLevelInfo level = chosen(LEVEL, form.level(), cefrLevelService.findAll(), CefrLevelInfo::name, faults);
        StudyLanguage language = chosen(
                STUDY_LANGUAGE,
                form.studyLanguage(),
                languageService.findStudyLanguages(),
                StudyLanguage::code,
                faults);
        // A form of a user who only learns has no such field: there is nothing to choose.
        Audience audience = form.audience() == null
                ? Audience.SELF
                : Audience.of(form.audience()).orElse(null);
        if (audience == null) {
            faults.add(new Violation(AUDIENCE, UNKNOWN));
        }
        if (!form.rightsConfirmed()) {
            faults.add(new Violation(RIGHTS_CONFIRMED, ASSERT_TRUE));
        }
        if (!faults.isEmpty()) {
            throw new InvalidInputException(faults);
        }
        if (!user.roles().contains(audience == Audience.STUDENTS ? Role.TEACHER : Role.LEARNER)) {
            throw new RefusalException(ErrorCode.FORBIDDEN);
        }
        try (TemporaryCopy copy = TemporaryCopy.of(form.file().content(), workingFolder)) {
            CheckedFile checked = fileCheck.check(copy.path());
            String key = storage.put(FileKind.MATERIAL, new FileSystemResource(copy.path()));
            // Every file that passed the check has text on one of its pages at least.
            MaterialFile file = new MaterialFile(key, checked.sizeBytes(), checked.pageCount(), true);
            SavedMaterial saved = savedWithItsFile(user.id(), name, file, language, level, audience);
            // After the operation: what was not saved does not get into the log.
            EVENTS.event(MATERIAL_UPLOAD, user.id());
            if (saved.courseCreated()) {
                EVENTS.event(COURSE_CREATE, user.id());
            }
            return ownMaterial(saved.material(), language, level, audience);
        }
    }

    private SavedMaterial savedWithItsFile(
            Long userId,
            String name,
            MaterialFile file,
            StudyLanguage language,
            CefrLevelInfo level,
            Audience audience) {
        AtomicBoolean isWritten = new AtomicBoolean();
        try {
            return savedAlsoBesideAnotherFirstUpload(() -> {
                isWritten.set(false);
                return transactions.execute(transaction -> {
                    SavedMaterial saved = materials.save(userId, name, file, language, level, audience);
                    isWritten.set(true);
                    return saved;
                });
            });
        } catch (DataIntegrityViolationException e) {
            // The database has answered that it keeps nothing of the operation, also when it answers at its end.
            deleteStored(file.location());
            throw e;
        } catch (RuntimeException e) {
            if (isWritten.get()) {
                // The end of the operation was not confirmed: the row may be there, and it needs its file.
                EVENTS.failure(POSSIBLE_ORPHAN_FILE, "file.path", file.location(), e);
            } else {
                deleteStored(file.location());
            }
            throw e;
        }
    }

    // Two first uploads at once: the other one has just opened the course, and a new operation finds it.
    private static SavedMaterial savedAlsoBesideAnotherFirstUpload(Supplier<SavedMaterial> operation) {
        try {
            return operation.get();
        } catch (DataIntegrityViolationException e) {
            if (LearningLinks.isOpenedByAnotherRequest(e)) {
                return operation.get();
            }
            throw e;
        }
    }

    private void deleteStored(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException e) {
            // Only written down: the user must get the answer to the first failure.
            EVENTS.failure(ORPHAN_FILE, "file.path", key, e);
        }
    }

    private static String nameOf(UploadedFile file, List<Violation> faults) {
        String name = null;
        if (file == null) {
            faults.add(new Violation(FILE, MISSING));
        } else if (sizeOf(file) == 0) {
            faults.add(new Violation(FILE, EMPTY));
        } else {
            name = DisplayName.checked(FILE, MaterialName.of(file.name()), faults);
        }
        return name;
    }

    private static long sizeOf(UploadedFile file) {
        try {
            return file.content().contentLength();
        } catch (IOException e) {
            throw new UncheckedIOException("The size of the uploaded file cannot be read", e);
        }
    }

    // Compared in memory, not in the database: a form with a file may carry a character that a query cannot hold.
    private static <T> T chosen(
            String field, String value, List<T> choices, Function<T, String> wordOf, List<Violation> faults) {
        if (value == null || value.isBlank()) {
            faults.add(new Violation(field, NOT_BLANK));
            return null;
        }
        return choices.stream()
                .filter(choice -> wordOf.apply(choice).equals(value))
                .findFirst()
                .orElseGet(() -> {
                    faults.add(new Violation(field, UNKNOWN));
                    return null;
                });
    }

    private static OwnMaterial ownMaterial(
            Material material, StudyLanguage language, CefrLevelInfo level, Audience audience) {
        return new OwnMaterial(
                material.getPublicCode(),
                material.getName(),
                level.name(),
                language.code(),
                audience.getWord(),
                material.getProcessingStatus().getWord(),
                // No run of parsing can have begun before the upload is answered.
                ParsingState.QUEUED.getWord(),
                null,
                material.getFile().sizeBytes(),
                material.getFile().pageCount(),
                material.getUploadedAt());
    }
}
