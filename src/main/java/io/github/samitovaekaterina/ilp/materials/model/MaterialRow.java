package io.github.samitovaekaterina.ilp.materials.model;

import java.time.Instant;

/** A material as one query reads it for its owner; it is no table class and is never saved. */
public record MaterialRow(
        String publicCode,
        String name,
        String level,
        String studyLanguage,
        Long courseId,
        ProcessingStatus status,
        boolean isBeingParsed,
        ParsingOutcome lastOutcome,
        int sizeBytes,
        int pageCount,
        Instant uploadedAt,
        long exerciseCount,
        long pendingFlagCount,
        long approvedExerciseCount,
        boolean canBeDeleted) {}
