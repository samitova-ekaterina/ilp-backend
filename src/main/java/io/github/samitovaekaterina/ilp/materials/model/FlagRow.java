package io.github.samitovaekaterina.ilp.materials.model;

/** A flag of a run; the number of the task is empty for a flag on a whole exercise. */
public record FlagRow(
        Long rowId,
        String publicCode,
        Long exerciseRowId,
        Integer taskNumber,
        String placeInTask,
        String reason,
        FlagStatus status,
        String originalValue) {}
