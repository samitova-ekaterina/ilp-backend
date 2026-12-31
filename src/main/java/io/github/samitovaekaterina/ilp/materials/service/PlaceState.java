package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.model.ExerciseStatus;
import io.github.samitovaekaterina.ilp.materials.model.FlagStatus;

/** What decides which actions a flagged place has: the flag and the state of its exercise. */
record PlaceState(String reason, boolean onTask, FlagStatus status, boolean hasType, ExerciseStatus exerciseStatus) {}
