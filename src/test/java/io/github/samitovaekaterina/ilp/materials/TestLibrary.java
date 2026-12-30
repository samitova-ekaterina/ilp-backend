package io.github.samitovaekaterina.ilp.materials;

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

/** The library of materials on rows held in memory, all of one owner: for fast tests of its rules. */
public final class TestLibrary {

    public static final long OWNER = 5;

    public static final String CODE = "K7WQM2XR9A";

    public static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    /** The pause before the next reading of a material that is processed, in seconds. */
    public static final int PAUSE = 7;

    /** The rows of the owner by their codes. */
    public final Map<String, MaterialRow> rows = new HashMap<>();

    /** Every question to the rows, in the order of asking. */
    public final List<String> questions = new ArrayList<>();

    public MaterialLibrary library() {
        return new MaterialLibrary(new Rows(), new LibrarySettings(PAUSE));
    }

    /** A row with the code above; a material outside a course has no number of one. */
    public static MaterialRow row(
            ProcessingStatus status, boolean isBeingParsed, ParsingOutcome lastOutcome, Long courseId) {
        return new MaterialRow(
                CODE, "Unit 5", "B1", "en", courseId, status, isBeingParsed, lastOutcome, 2048, 7, UPLOADED);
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
    }
}
