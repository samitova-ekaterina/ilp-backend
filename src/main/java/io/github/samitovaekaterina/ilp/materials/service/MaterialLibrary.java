package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.materials.model.LevelCount;
import io.github.samitovaekaterina.ilp.materials.model.MaterialRow;
import io.github.samitovaekaterina.ilp.materials.model.ParsingOutcome;
import io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** What a user reads about the own materials. */
@Service
public class MaterialLibrary {

    static final String MATERIAL_ACCESS = "material-access";

    static final String AUDIENCE = "audience";

    static final String SORT = "sort";

    static final String UNKNOWN = "unknown";

    private static final EventLog EVENTS = EventLog.of(MaterialLibrary.class);

    // How a run ends when its material is not parsed; another outcome beside that status is a fault of the data.
    private static final Set<ParsingOutcome> REASONS = EnumSet.of(ParsingOutcome.TIMED_OUT, ParsingOutcome.FAILED);

    private final MaterialRepository materials;

    private final LibrarySettings settings;

    public MaterialLibrary(MaterialRepository materials, LibrarySettings settings) {
        this.materials = materials;
        this.settings = settings;
    }

    /**
     * Gives a material of the user with the state of its parsing. Refuses a material of another user, an archived one
     * and a missing one with the same answer. Writes an attempt to read a material of another user to the event log.
     */
    @Transactional(readOnly = true)
    public OwnMaterial ownMaterial(Long userId, String publicCode) {
        return ownMaterial(ownRow(userId, publicCode));
    }

    /**
     * Gives a material of the user with its numbers, as a row of the library holds them. Refuses and writes to the
     * event log as the reading of one material does.
     */
    @Transactional(readOnly = true)
    public MaterialRow ownRow(Long userId, String publicCode) {
        // A value that cannot be a code is no code of a row: the database is not asked about it.
        if (!RandomCodes.isPublicCode(publicCode)) {
            throw new RefusalException(ErrorCode.MATERIAL_NOT_FOUND);
        }
        return materials.findOwnRow(publicCode, userId).orElseThrow(() -> notOwn(userId, publicCode));
    }

    /**
     * Gives a page of the materials of the user that are not archived, by the level. Takes the number and the size of
     * the page alone. Refuses an audience and an order it does not know, both in one answer. Reads the rows and their
     * number from one snapshot of the database.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<LibraryMaterial> ownMaterials(Long userId, LibraryQuery query, Pageable page) {
        Optional<Shelf> named = shelf(query.audience());
        Optional<LevelOrder> order = LevelOrder.of(query.sort());
        List<Violation> faults = new ArrayList<>();
        if (named.isEmpty()) {
            faults.add(new Violation(AUDIENCE, UNKNOWN));
        }
        if (order.isEmpty()) {
            faults.add(new Violation(SORT, UNKNOWN));
        }
        // The list of faults decides. The values are asked as well: a code analyser cannot tie them to the list.
        if (!faults.isEmpty() || named.isEmpty() || order.isEmpty()) {
            throw new InvalidInputException(faults);
        }
        Shelf shelf = named.get();
        Pageable place = PageRequest.of(page.getPageNumber(), page.getPageSize());
        long total = materials.countOwn(userId, shelf.inCourse(), shelf.outsideCourse());
        // A page after the last one is empty; its rows are not asked for, and a number past any row is no fault.
        List<MaterialRow> rows = place.getOffset() >= total
                ? List.of()
                : materials.findOwnRows(
                        userId, shelf.inCourse(), shelf.outsideCourse(), order.get() == LevelOrder.DESCENDING, place);
        return new PageImpl<>(
                rows.stream().map(MaterialLibrary::libraryMaterial).toList(), place, total);
    }

    /**
     * Counts the materials of the user that are not archived by the level, from the lowest level up. Those without a
     * level come last. Refuses an audience it does not know.
     */
    @Transactional(readOnly = true)
    public List<LevelCount> ownMaterialsByLevel(Long userId, List<String> audience) {
        Shelf shelf =
                shelf(audience).orElseThrow(() -> new InvalidInputException(List.of(new Violation(AUDIENCE, UNKNOWN))));
        return materials.countOwnByLevel(userId, shelf.inCourse(), shelf.outsideCourse());
    }

    /** Tells after how many seconds to ask about the material again. Empty when its processing has ended. */
    public Optional<Integer> secondsUntilTheNextReading(OwnMaterial material) {
        return material.state() == null ? Optional.empty() : Optional.of(settings.pollAfterSeconds());
    }

    // The answer of a material that does not exist: it tells nobody whether another user has such a material.
    private RefusalException notOwn(Long userId, String publicCode) {
        if (materials.existsByPublicCodeAndOwnerUserIdNot(publicCode, userId)) {
            EVENTS.refusal(MATERIAL_ACCESS, ErrorCode.FORBIDDEN, userId);
        }
        return new RefusalException(ErrorCode.MATERIAL_NOT_FOUND);
    }

    // The materials an audience names: all without the parameter, those of one known word, empty for anything else.
    private static Optional<Shelf> shelf(List<String> audience) {
        if (audience == null) {
            return Optional.of(new Shelf(true, true));
        }
        if (audience.size() != 1) {
            return Optional.empty();
        }
        return Audience.of(audience.getFirst())
                .map(known -> new Shelf(known == Audience.SELF, known == Audience.STUDENTS));
    }

    private static LibraryMaterial libraryMaterial(MaterialRow row) {
        return new LibraryMaterial(
                row.publicCode(),
                row.name(),
                row.level(),
                row.status().getWord(),
                state(row),
                outcome(row),
                row.exerciseCount(),
                row.pendingFlagCount(),
                row.approvedExerciseCount(),
                row.canBeDeleted());
    }

    private static String state(MaterialRow row) {
        ParsingState state = row.isBeingParsed() ? ParsingState.PARSING : ParsingState.QUEUED;
        return row.status() == ProcessingStatus.PROCESSING ? state.getWord() : null;
    }

    private static String outcome(MaterialRow row) {
        boolean hasAReason = row.status() == ProcessingStatus.NOT_PARSED && REASONS.contains(row.lastOutcome());
        return hasAReason ? row.lastOutcome().getWord() : null;
    }

    private static OwnMaterial ownMaterial(MaterialRow row) {
        return new OwnMaterial(
                row.publicCode(),
                row.name(),
                row.level(),
                row.studyLanguage(),
                (row.courseId() == null ? Audience.STUDENTS : Audience.SELF).getWord(),
                row.status().getWord(),
                state(row),
                outcome(row),
                row.sizeBytes(),
                row.pageCount(),
                row.uploadedAt());
    }

    /** Which materials a request is about, those in a course of the user's own, those outside any, or both. */
    private record Shelf(boolean inCourse, boolean outsideCourse) {}
}
