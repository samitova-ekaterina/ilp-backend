package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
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
import java.util.function.Function;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;

/** Turns an uploaded file into a material: checks the form and the file, then saves the file and the row. */
@Service
public class MaterialUpload {

    static final String ORPHAN_FILE = "orphan-file";

    static final String FILE = "file";
    static final String LEVEL = "level";
    static final String STUDY_LANGUAGE = "studyLanguage";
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

    private final Path workingFolder;

    public MaterialUpload(
            CefrLevelService cefrLevelService,
            LanguageService languageService,
            UploadedFileCheck fileCheck,
            FileStorage storage,
            Materials materials,
            UploadSettings settings) {
        this.cefrLevelService = cefrLevelService;
        this.languageService = languageService;
        this.fileCheck = fileCheck;
        this.storage = storage;
        this.materials = materials;
        this.workingFolder = Path.of(settings.workingFolder());
    }

    /**
     * Saves an uploaded file as a material of the user that waits for parsing. Refuses with every fault of the form in
     * one answer. Then refuses a file that cannot become a material. A refused upload leaves neither a row nor a file.
     * When the row cannot be saved, the stored file is deleted. A file that cannot be deleted is written to the event
     * log with its key.
     */
    public OwnMaterial upload(Long userId, NewMaterial form) {
        List<Violation> faults = new ArrayList<>();
        String name = nameOf(form.file(), faults);
        CefrLevelInfo level = chosen(LEVEL, form.level(), cefrLevelService.findAll(), CefrLevelInfo::name, faults);
        StudyLanguage language = chosen(
                STUDY_LANGUAGE,
                form.studyLanguage(),
                languageService.findStudyLanguages(),
                StudyLanguage::code,
                faults);
        if (!form.rightsConfirmed()) {
            faults.add(new Violation(RIGHTS_CONFIRMED, ASSERT_TRUE));
        }
        if (!faults.isEmpty()) {
            throw new InvalidInputException(faults);
        }
        try (TemporaryCopy copy = TemporaryCopy.of(form.file().content(), workingFolder)) {
            CheckedFile checked = fileCheck.check(copy.path());
            String key = storage.put(FileKind.MATERIAL, new FileSystemResource(copy.path()));
            // Every file that passed the check has text on one of its pages at least.
            MaterialFile file = new MaterialFile(key, checked.sizeBytes(), checked.pageCount(), true);
            Material saved = savedOrTheFileDeleted(userId, name, file, language, level);
            return ownMaterial(saved, language, level);
        }
    }

    private Material savedOrTheFileDeleted(
            Long userId, String name, MaterialFile file, StudyLanguage language, CefrLevelInfo level) {
        try {
            return materials.save(userId, name, file, language.id(), level.id());
        } catch (RuntimeException e) {
            deleteStored(file.location());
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

    private static OwnMaterial ownMaterial(Material material, StudyLanguage language, CefrLevelInfo level) {
        return new OwnMaterial(
                material.getPublicCode(),
                material.getName(),
                level.name(),
                language.code(),
                material.getProcessingStatus().getWord(),
                material.getFile().sizeBytes(),
                material.getFile().pageCount(),
                material.getUploadedAt());
    }
}
