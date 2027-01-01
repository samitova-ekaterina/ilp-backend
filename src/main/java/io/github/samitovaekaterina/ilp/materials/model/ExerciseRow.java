package io.github.samitovaekaterina.ilp.materials.model;

/** An exercise of a run as the check of parsing shows it, with the number of its places to check. */
public record ExerciseRow(
        Long rowId,
        String publicCode,
        String number,
        String title,
        String instruction,
        int page,
        ExerciseStatus status,
        boolean excluded,
        String type,
        long placesToCheck) {}
