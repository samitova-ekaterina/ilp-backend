package io.github.samitovaekaterina.ilp.groups.service;

/** What a user sees of a group before joining it by its invitation. */
public record InvitationPreview(String groupName, String teacherName, String studyLanguage) {}
