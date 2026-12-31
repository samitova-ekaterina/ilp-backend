package io.github.samitovaekaterina.ilp.materials.service;

import java.util.List;

/** The flagged places of a material in the order of the document, with the numbers of what is left. */
public record PlacesToCheck(long pendingFlagCount, long readyExerciseCount, List<FlaggedPlace> places) {}
