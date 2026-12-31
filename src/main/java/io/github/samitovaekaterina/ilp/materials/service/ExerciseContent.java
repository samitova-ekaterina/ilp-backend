package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import java.util.List;
import java.util.Map;

/** What parsing kept of an exercise whose type it did not recognise; the shared part may be null. */
public record ExerciseContent(Map<String, Object> sharedBody, List<TaskRow> tasks) {}
