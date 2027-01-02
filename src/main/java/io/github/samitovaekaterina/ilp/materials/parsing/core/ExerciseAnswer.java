package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.List;

/** An answer of the key: its number, its text as in the document and the words it is made of. */
record ExerciseAnswer(int number, String text, List<PageLine> lines) {

    ExerciseAnswer {
        lines = List.copyOf(lines);
    }
}
