package io.github.samitovaekaterina.ilp.materials.service;

/** A material in a row of its owner's library; a state or an outcome that does not apply is null. */
public record LibraryMaterial(
        String id,
        String name,
        String level,
        String status,
        String state,
        String outcome,
        long exerciseCount,
        long pendingFlagCount,
        long approvedExerciseCount,
        boolean canDelete) {}
