package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.materials.model.LevelCount;
import io.swagger.v3.oas.annotations.media.Schema;

/** How many materials of the user have a level. */
public record MaterialLevelCountResponse(
        @Schema(
                types = {"string", "null"},
                description = "Null for the materials without a level.")
        String level,

        long count) {

    static MaterialLevelCountResponse from(LevelCount count) {
        return new MaterialLevelCountResponse(count.level(), count.count());
    }
}
