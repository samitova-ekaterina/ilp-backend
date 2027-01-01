package io.github.samitovaekaterina.ilp.materials.model;

/** How many places to check have a reason, as one query counts them. */
public record ReasonCount(String reason, long count) {}
