package io.github.samitovaekaterina.ilp.materials;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.time.TestClock;
import io.github.samitovaekaterina.ilp.groups.TestGroups;
import io.github.samitovaekaterina.ilp.materials.model.LevelCount;
import io.github.samitovaekaterina.ilp.materials.model.Material;
import io.github.samitovaekaterina.ilp.materials.model.MaterialRow;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfBoxReader;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import io.github.samitovaekaterina.ilp.materials.service.MaterialUpload;
import io.github.samitovaekaterina.ilp.materials.service.Materials;
import io.github.samitovaekaterina.ilp.materials.service.UploadSettings;
import io.github.samitovaekaterina.ilp.materials.service.UploadedFileCheck;
import io.github.samitovaekaterina.ilp.reference.TestCefrLevels;
import io.github.samitovaekaterina.ilp.reference.TestLanguages;
import io.github.samitovaekaterina.ilp.reference.repository.CefrLevelRepository;
import io.github.samitovaekaterina.ilp.reference.repository.LanguageRepository;
import io.github.samitovaekaterina.ilp.reference.service.CefrLevelService;
import io.github.samitovaekaterina.ilp.reference.service.LanguageService;
import io.github.samitovaekaterina.ilp.storage.service.FileKind;
import io.github.samitovaekaterina.ilp.storage.service.FileStorage;
import io.github.samitovaekaterina.ilp.storage.service.StorageException;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.function.Consumer;
import org.springframework.core.io.Resource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.util.unit.DataSize;

/** The upload of materials on stand-ins held in memory, with the real check of a file: for fast tests of the rules. */
public final class TestMaterials {

    public static final Instant NOW = TestRegistration.NOW;

    public static final int LARGEST_FILE = 100_000;

    public static final int MOST_PAGES = 3;

    public static final long ID_OF_A1 = 11;

    public static final long ID_OF_B1 = 13;

    public static final long ID_OF_ENGLISH = 1;

    public static final long ID_OF_RUSSIAN = 2;

    public final TestClock clock = new TestClock(NOW);

    /** The learning links and the own courses. */
    public final TestGroups groups = new TestGroups();

    public final List<Material> savedMaterials = new ArrayList<>();

    /** The stored files by their keys, in the order of storing. */
    public final Map<String, byte[]> storedFiles = new LinkedHashMap<>();

    /** What the application was told, in the order of telling. */
    public final List<Object> events = new ArrayList<>();

    /** The steps that leave a trace, in their order: a file is stored, the time is read, a file is deleted. */
    public final List<String> steps = new ArrayList<>();

    /** Set by a test: what happens to the copy of the file right after it is stored. */
    public Consumer<Path> atTheStoring = copy -> {};

    /** Set by a test: the database refuses the row. */
    public RuntimeException theRowIsRefusedWith;

    /** Set by a test: how the end of the transaction fails; only a broken rule of the data takes the row back. */
    public RuntimeException theEndFailsWith;

    /** Set by a test: what happens right before the end of the transaction. */
    public Runnable atTheEnd = () -> {};

    /** Set by a test: the storage does not take the file. */
    public boolean theStorageTakesNothing;

    /** Set by a test: the storage does not delete the file. */
    public boolean theStorageDeletesNothing;

    public final LanguageRepository languages = TestLanguages.repositoryOf(
            TestLanguages.language(ID_OF_ENGLISH, "en", "English"),
            TestLanguages.language(ID_OF_RUSSIAN, "ru", "Russian"));

    public final CefrLevelRepository levels = TestCefrLevels.repositoryOf(
            TestCefrLevels.level(ID_OF_A1, "A1", 1), TestCefrLevels.level(ID_OF_B1, "B1", 3));

    private final UploadSettings settings;

    /** The folder is the one an uploaded file lies in while it is checked. */
    public TestMaterials(Path workingFolder) {
        settings = new UploadSettings(DataSize.ofBytes(LARGEST_FILE), MOST_PAGES, workingFolder.toString());
        clock.onEachReading(() -> steps.add("the time is read"));
    }

    public MaterialUpload materialUpload() {
        return new MaterialUpload(
                new CefrLevelService(levels),
                new LanguageService(languages),
                new UploadedFileCheck(
                        new PdfBoxReader(settings.workingFolder()), LARGEST_FILE, MOST_PAGES, Clock.systemUTC()),
                new Files(),
                new Materials(new Rows(), groups.learningLinks(), new RandomCodes(new Random(1)), events::add, clock),
                new Transactions(),
                settings);
    }

    private final class Rows implements MaterialRepository {

        @Override
        public Material save(Material material) {
            if (theRowIsRefusedWith != null) {
                throw theRowIsRefusedWith;
            }
            ReflectionTestUtils.setField(material, "id", 100L + savedMaterials.size());
            savedMaterials.add(material);
            groups.takingBack.add(() -> savedMaterials.remove(material));
            return material;
        }

        @Override
        public Optional<Material> findById(Long id) {
            throw new AssertionError("The upload reads no material");
        }

        @Override
        public Optional<Material> lockById(Long id) {
            throw new AssertionError("The upload locks no row");
        }

        @Override
        public boolean existsByPublicCode(String publicCode) {
            return savedMaterials.stream()
                    .anyMatch(material -> material.getPublicCode().equals(publicCode));
        }

        @Override
        public boolean existsByPublicCodeAndOwnerUserIdNot(String publicCode, Long ownerUserId) {
            throw new AssertionError("The upload asks about no material of another user");
        }

        @Override
        public Optional<MaterialRow> findOwnRow(String publicCode, Long ownerUserId) {
            throw new AssertionError("The upload reads no row of the library");
        }

        @Override
        public List<MaterialRow> findOwnRows(
                Long ownerUserId, boolean inCourse, boolean outsideCourse, boolean descending, Pageable page) {
            throw new AssertionError("The upload reads no row of the library");
        }

        @Override
        public long countOwn(Long ownerUserId, boolean inCourse, boolean outsideCourse) {
            throw new AssertionError("The upload counts no materials");
        }

        @Override
        public List<LevelCount> countOwnByLevel(Long ownerUserId, boolean inCourse, boolean outsideCourse) {
            throw new AssertionError("The upload counts no materials");
        }

        @Override
        public Optional<Long> findOwnId(String publicCode, Long ownerUserId) {
            throw new AssertionError("The upload locks no row");
        }
    }

    private final class Transactions implements PlatformTransactionManager {

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            groups.takingBack.clear();
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            atTheEnd.run();
            if (theEndFailsWith instanceof DataIntegrityViolationException) {
                takeBack();
            }
            if (theEndFailsWith != null) {
                throw theEndFailsWith;
            }
        }

        @Override
        public void rollback(TransactionStatus status) {
            takeBack();
        }

        // Only what this operation has written: the rows of the earlier ones and of other requests stay.
        private void takeBack() {
            groups.takingBack.forEach(Runnable::run);
        }
    }

    private final class Files implements FileStorage {

        @Override
        public String put(FileKind kind, Resource content) {
            FileStorage.requireReadableAgain(content);
            if (theStorageTakesNothing) {
                throw new StorageException("The file cannot be stored");
            }
            steps.add("a file is stored");
            String key = kind.newKey();
            try {
                storedFiles.put(key, content.getContentAsByteArray());
                atTheStoring.accept(content.getFilePath());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return key;
        }

        @Override
        public InputStream open(String key) {
            return new ByteArrayInputStream(storedFiles.get(key));
        }

        @Override
        public void delete(String key) {
            if (theStorageDeletesNothing) {
                throw new StorageException("The file cannot be deleted");
            }
            steps.add("a file is deleted");
            storedFiles.remove(key);
        }

        @Override
        public void checkAccess() {
            throw new AssertionError("The upload does not ask about the state of the storage");
        }
    }
}
