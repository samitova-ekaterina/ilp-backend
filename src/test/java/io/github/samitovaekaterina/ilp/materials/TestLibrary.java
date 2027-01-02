package io.github.samitovaekaterina.ilp.materials;

import io.github.samitovaekaterina.ilp.materials.model.LevelCount;
import io.github.samitovaekaterina.ilp.materials.model.Material;
import io.github.samitovaekaterina.ilp.materials.model.MaterialRow;
import io.github.samitovaekaterina.ilp.materials.model.ParsingOutcome;
import io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import io.github.samitovaekaterina.ilp.materials.service.LibrarySettings;
import io.github.samitovaekaterina.ilp.materials.service.MaterialLibrary;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

/** The library of materials on rows held in memory, all of one owner: for fast tests of its rules. */
public final class TestLibrary {

    public static final long OWNER = 5;

    public static final String CODE = "K7WQM2XR9A";

    /** The number of the row that is locked, and the number of the language of its material. */
    public static final long ROW_NUMBER = 1;

    public static final long LANGUAGE = 3;

    public static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    /** The pause before the next reading of a material that is processed, in seconds. */
    public static final int PAUSE = 7;

    /** The rows of the owner by their codes. */
    public final Map<String, MaterialRow> rows = new HashMap<>();

    /** The rows of the page that the owner is given, whatever page is asked for, and the number of rows before it. */
    public final List<MaterialRow> page = new ArrayList<>();

    public long before;

    /** The numbers of the materials of the owner by the level. */
    public final List<LevelCount> levels = new ArrayList<>();

    /** Every question to the rows, in the order of asking. */
    public final List<String> questions = new ArrayList<>();

    public MaterialLibrary library() {
        return new MaterialLibrary(rowsOfTheOwner(), new LibrarySettings(PAUSE));
    }

    public MaterialRepository rowsOfTheOwner() {
        return new Rows();
    }

    /** A row with the code above; a material outside a course has no number of one. */
    public static MaterialRow row(
            ProcessingStatus status, boolean isBeingParsed, ParsingOutcome lastOutcome, Long courseId) {
        return new MaterialRow(
                CODE,
                "Unit 5",
                "B1",
                "en",
                courseId,
                status,
                isBeingParsed,
                lastOutcome,
                2048,
                7,
                UPLOADED,
                0,
                0,
                0,
                true);
    }

    private final class Rows implements MaterialRepository {

        @Override
        public Optional<MaterialRow> findOwnRow(String publicCode, Long ownerUserId) {
            questions.add("row " + publicCode);
            return ownerUserId == OWNER ? Optional.ofNullable(rows.get(publicCode)) : Optional.empty();
        }

        @Override
        public boolean existsByPublicCodeAndOwnerUserIdNot(String publicCode, Long ownerUserId) {
            questions.add("another owner " + publicCode);
            return ownerUserId != OWNER && rows.containsKey(publicCode);
        }

        @Override
        public long countOwn(Long ownerUserId, boolean inCourse, boolean outsideCourse) {
            questions.add("number" + shelf(inCourse, outsideCourse));
            return ownerUserId == OWNER ? page.size() + before : 0;
        }

        @Override
        public List<MaterialRow> findOwnRows(
                Long ownerUserId, boolean inCourse, boolean outsideCourse, boolean descending, Pageable place) {
            questions.add("rows" + shelf(inCourse, outsideCourse) + (descending ? " down" : " up") + ", page "
                    + place.getPageNumber() + " of " + place.getPageSize() + ", sorted "
                    + place.getSort().isSorted());
            return ownerUserId == OWNER ? List.copyOf(page) : List.of();
        }

        @Override
        public List<LevelCount> countOwnByLevel(Long ownerUserId, boolean inCourse, boolean outsideCourse) {
            questions.add("levels" + shelf(inCourse, outsideCourse));
            return ownerUserId == OWNER ? List.copyOf(levels) : List.of();
        }

        private static String shelf(boolean inCourse, boolean outsideCourse) {
            return (inCourse ? " in a course" : "") + (outsideCourse ? " outside a course" : "");
        }

        @Override
        public Optional<Material> lockById(Long id) {
            questions.add("lock " + id);
            Material material = new Material() {};
            ReflectionTestUtils.setField(material, "studyLanguageId", LANGUAGE);
            return Optional.of(material);
        }

        @Override
        public boolean existsByPublicCode(String publicCode) {
            throw new AssertionError("The library does not ask whether a code is taken");
        }

        @Override
        public Material save(Material material) {
            throw new AssertionError("The library saves nothing");
        }

        @Override
        public Optional<Material> findById(Long id) {
            throw new AssertionError("The library reads no material by the number of its row");
        }

        @Override
        public Optional<Long> findOwnId(String publicCode, Long ownerUserId) {
            questions.add("number " + publicCode);
            return ownerUserId == OWNER && rows.containsKey(publicCode) ? Optional.of(ROW_NUMBER) : Optional.empty();
        }
    }
}
