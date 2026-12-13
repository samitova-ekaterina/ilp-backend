package io.github.samitovaekaterina.ilp.groups.service;

/** A group in the list of the groups of a teacher. */
public record OwnGroupInList(String id, String name, String studyLanguage, long memberCount) {}
