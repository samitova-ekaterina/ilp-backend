package io.github.samitovaekaterina.ilp.groups.service;

import java.time.Instant;
import java.util.List;

/** An open learning link as its learner sees it; the teacher is null for a link with an own course. */
public record OwnLink(
        String id, String kind, String studyLanguage, String teacherName, Instant startedAt, List<LinkGroup> groups) {}
