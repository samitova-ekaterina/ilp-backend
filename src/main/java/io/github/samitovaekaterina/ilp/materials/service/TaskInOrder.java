package io.github.samitovaekaterina.ilp.materials.service;

import java.util.Map;

/** A task of a course in the order of study, with its body, the right answers included. */
public record TaskInOrder(Long taskId, Long courseId, Map<String, Object> body) {}
