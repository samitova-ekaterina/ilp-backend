package io.github.samitovaekaterina.ilp.materials.model;

import io.github.samitovaekaterina.ilp.common.json.FrozenJson;
import java.util.Map;

/** A task with its exercise, the right answers included, where the instruction and the shared body may be null. */
public record StudyTaskRow(
        Long taskId,
        Long courseId,
        String exerciseCode,
        String typeCode,
        String instruction,
        Map<String, Object> sharedBody,
        int number,
        String text,
        Map<String, Object> body) {

    public StudyTaskRow {
        sharedBody = FrozenJson.copyOf(sharedBody);
        body = FrozenJson.copyOfRequired(body);
    }
}
