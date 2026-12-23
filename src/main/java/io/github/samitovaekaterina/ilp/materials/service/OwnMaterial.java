package io.github.samitovaekaterina.ilp.materials.service;

import java.time.Instant;

/** A material as its owner sees it. */
public record OwnMaterial(
        String id,
        String name,
        String level,
        String studyLanguage,
        String audience,
        String status,
        int sizeBytes,
        int pageCount,
        Instant uploadedAt) {}
