package io.github.samitovaekaterina.ilp.reference.service;

/** What another module may know about a policy version: the number of its row and the version number. */
public record PolicyInfo(Long id, String versionNumber) {}
