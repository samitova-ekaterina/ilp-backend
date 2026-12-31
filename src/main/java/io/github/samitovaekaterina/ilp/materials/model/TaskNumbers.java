package io.github.samitovaekaterina.ilp.materials.model;

/** How many tasks a run has without excluded exercises; a place on an exercise is on all its tasks. */
public record TaskNumbers(long total, long notParsed, long flagged) {}
