package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.List;

/** An exercise of a document: its heading, all its lines and what was read in them. */
record ExerciseBlock(String number, String title, int page, List<PageLine> lines, ExerciseBody body) {

    // A title that the book does not give is empty.
    ExerciseBlock {
        lines = List.copyOf(lines);
    }

    ExerciseLayout layout() {
        return ExerciseLayout.of(body);
    }
}
