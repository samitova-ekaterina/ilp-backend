package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.List;

/** The exercises of a document and the answers and the pages that gave nothing to them. */
record DocumentStructure(
        ExerciseMarking marking,
        List<ExerciseBlock> exercises,
        List<KeyPart> answersWithoutAnExercise,
        List<Integer> pagesWithoutText) {

    // The marking is the one that the exercises were found by.
    DocumentStructure {
        exercises = List.copyOf(exercises);
        answersWithoutAnExercise = List.copyOf(answersWithoutAnExercise);
        pagesWithoutText = List.copyOf(pagesWithoutText);
    }
}
