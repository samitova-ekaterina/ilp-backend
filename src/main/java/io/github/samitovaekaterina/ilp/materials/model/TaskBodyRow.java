package io.github.samitovaekaterina.ilp.materials.model;

import io.github.samitovaekaterina.ilp.common.json.FrozenJson;
import java.util.Map;

/** A task of a course with a copy of its body, the right answers included. */
public record TaskBodyRow(Long taskId, Long courseId, Map<String, Object> body) {

    public TaskBodyRow {
        body = FrozenJson.copyOfRequired(body);
    }
}
