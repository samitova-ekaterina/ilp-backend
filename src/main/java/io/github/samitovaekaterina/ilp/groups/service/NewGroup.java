package io.github.samitovaekaterina.ilp.groups.service;

/** A new group from its form: a value that breaks a rule is null, and its fault is reported apart. */
record NewGroup(String name, Long studyLanguageId, String teacherName) {}
