package io.github.samitovaekaterina.ilp.groups.service;

/** A new group as its form gives it: a value that breaks a rule is null, and its fault is named apart. */
record NewGroup(String name, Long studyLanguageId, String teacherName) {}
