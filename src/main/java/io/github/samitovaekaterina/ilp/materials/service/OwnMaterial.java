package io.github.samitovaekaterina.ilp.materials.service;

import java.time.Instant;

/** A material as its owner sees it; a state or an outcome that does not apply is null. */
public record OwnMaterial(
        String id,
        String name,
        String level,
        String studyLanguage,
        String audience,
        String status,
        String state,
        String outcome,
        int sizeBytes,
        int pageCount,
        Instant uploadedAt) {}
