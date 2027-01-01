package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.List;

/** The exercises of a document, the marking they were looked for by and the numbers of its pages without text. */
record DocumentStructure(ExerciseMarking marking, List<ExerciseBlock> exercises, List<Integer> pagesWithoutText) {

    DocumentStructure {
        exercises = List.copyOf(exercises);
        pagesWithoutText = List.copyOf(pagesWithoutText);
    }
}
