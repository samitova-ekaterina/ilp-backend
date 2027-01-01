package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.List;

/** The exercises of a document in its order and the marking they were looked for by. */
record DocumentStructure(ExerciseMarking marking, List<ExerciseBlock> exercises) {

    DocumentStructure {
        exercises = List.copyOf(exercises);
    }
}
