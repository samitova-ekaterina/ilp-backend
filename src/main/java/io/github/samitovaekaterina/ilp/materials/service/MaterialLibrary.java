package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.common.log.EventLog;
import io.github.samitovaekaterina.ilp.materials.model.MaterialRow;
import io.github.samitovaekaterina.ilp.materials.model.ParsingOutcome;
import io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus;
import io.github.samitovaekaterina.ilp.materials.repository.MaterialRepository;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What a user reads about the own materials. */
@Service
public class MaterialLibrary {

    static final String MATERIAL_ACCESS = "material-access";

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
        // A value that cannot be a code is no code of a row: the database is not asked about it.
        if (!RandomCodes.isPublicCode(publicCode)) {
            throw new RefusalException(ErrorCode.MATERIAL_NOT_FOUND);
        }
        return materials
                .findOwnRow(publicCode, userId)
                .map(MaterialLibrary::ownMaterial)
                .orElseThrow(() -> notOwn(userId, publicCode));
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

    private static OwnMaterial ownMaterial(MaterialRow row) {
        boolean isProcessed = row.status() == ProcessingStatus.PROCESSING;
        ParsingState state = row.isBeingParsed() ? ParsingState.PARSING : ParsingState.QUEUED;
        boolean hasAReason = row.status() == ProcessingStatus.NOT_PARSED && REASONS.contains(row.lastOutcome());
        return new OwnMaterial(
                row.publicCode(),
                row.name(),
                row.level(),
                row.studyLanguage(),
                (row.courseId() == null ? Audience.STUDENTS : Audience.SELF).getWord(),
                row.status().getWord(),
                isProcessed ? state.getWord() : null,
                hasAReason ? row.lastOutcome().getWord() : null,
                row.sizeBytes(),
                row.pageCount(),
                row.uploadedAt());
    }
}
