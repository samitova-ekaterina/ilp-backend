package io.github.samitovaekaterina.ilp.materials.model;

/** How many materials of a user have a level, as one query counts them; a null level means none. */
public record LevelCount(String level, long count) {}
