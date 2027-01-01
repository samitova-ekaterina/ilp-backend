package io.github.samitovaekaterina.ilp.materials.model;

import io.github.samitovaekaterina.ilp.common.json.FrozenJson;
import java.util.Map;

/** A copy of what all tasks of an exercise share, or null when they share nothing. */
public record SharedBodyRow(Long exerciseRowId, Map<String, Object> sharedBody) {

    public SharedBodyRow {
        sharedBody = FrozenJson.copyOf(sharedBody);
    }
}
