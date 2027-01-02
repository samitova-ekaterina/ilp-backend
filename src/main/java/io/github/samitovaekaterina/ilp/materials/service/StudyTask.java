package io.github.samitovaekaterina.ilp.materials.service;

import java.util.Map;

/** A task a learner may study, the right answers included, where the instruction and the shared body may be null. */
public record StudyTask(
        Long taskId,
        Long courseId,
        String exerciseCode,
        String typeCode,
        String instruction,
        Map<String, Object> sharedBody,
        int number,
        String text,
        Map<String, Object> body) {}
