package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.model.ReasonCount;
import io.github.samitovaekaterina.ilp.materials.model.TaskNumbers;
import java.util.List;

/** What parsing has found in a material and what is left for its owner to check. */
public record ParsingReport(
        String id,
        String name,
        TaskNumbers tasks,
        List<ReasonCount> reasons,
        List<Integer> pagesWithoutText,
        long pendingFlagCount,
        long readyExerciseCount,
        long exerciseCount,
        long approvedExerciseCount,
        boolean canDelete) {}
