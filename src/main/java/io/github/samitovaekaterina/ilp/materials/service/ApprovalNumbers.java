package io.github.samitovaekaterina.ilp.materials.service;

/** The numbers of a material right after an approval, with the meaning they have in the report of parsing. */
public record ApprovalNumbers(long approvedExerciseCount, long pendingFlagCount, long readyExerciseCount) {}
