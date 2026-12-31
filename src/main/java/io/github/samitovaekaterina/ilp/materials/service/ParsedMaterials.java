package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.materials.model.MaterialRow;
import io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus;
import io.github.samitovaekaterina.ilp.materials.repository.ParsingRunRepository;
import org.springframework.stereotype.Component;

/** Finds the material whose parsing its owner checks. */
@Component
class ParsedMaterials {

    private final MaterialLibrary library;

    private final ParsingRunRepository runs;

    ParsedMaterials(MaterialLibrary library, ParsingRunRepository runs) {
        this.library = library;
        this.runs = runs;
    }

    /**
     * Gives a parsed material of the user. Must be called inside the transaction that reads the rest of the answer.
     * Refuses a material that is not the user's own and one that is not parsed.
     */
    ParsedMaterial own(Long userId, String publicCode) {
        MaterialRow row = library.ownRow(userId, publicCode);
        if (row.status() != ProcessingStatus.PARSED) {
            throw new RefusalException(ErrorCode.MATERIAL_NOT_PARSED);
        }
        return runs.findShownRun(publicCode)
                .map(run -> new ParsedMaterial(row, run))
                .orElseThrow(() -> new RefusalException(ErrorCode.MATERIAL_NOT_PARSED));
    }
}
