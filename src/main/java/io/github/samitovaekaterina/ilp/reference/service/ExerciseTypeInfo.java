package io.github.samitovaekaterina.ilp.reference.service;

import java.util.Map;

/** What other modules need of a type of exercises: its code and the schema of its bodies. */
public record ExerciseTypeInfo(String code, Map<String, Object> bodySchema) {}
