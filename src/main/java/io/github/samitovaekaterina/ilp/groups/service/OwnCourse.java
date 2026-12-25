package io.github.samitovaekaterina.ilp.groups.service;

/** The own course of a learner in a language: its row number, and whether it has just been created. */
public record OwnCourse(Long id, boolean created) {}
