package io.github.samitovaekaterina.ilp.materials.service;

import java.util.List;

/** What the author sends for a part of a task; what is null stays as it was. */
public record PartCorrection(String id, List<String> key, Boolean isExample) {}
