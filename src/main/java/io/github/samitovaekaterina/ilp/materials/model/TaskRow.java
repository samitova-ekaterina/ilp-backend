package io.github.samitovaekaterina.ilp.materials.model;

import io.github.samitovaekaterina.ilp.common.json.FrozenJson;
import java.util.Map;

/** A task of a run with a copy of its body. */
public record TaskRow(Long exerciseRowId, int number, String text, Map<String, Object> body, int page) {

    public TaskRow {
        body = FrozenJson.copyOfRequired(body);
    }
}
