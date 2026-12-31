package io.github.samitovaekaterina.ilp.materials.model;

import java.util.List;

/** The run of parsing whose exercises a material shows, as one query reads it. */
public record ShownRun(Long id, List<Integer> pagesWithoutText) {}
