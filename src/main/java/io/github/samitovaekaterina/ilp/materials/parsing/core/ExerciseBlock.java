package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.List;

/** An exercise of a document: what its heading and its first paragraph say, and all its lines. */
record ExerciseBlock(String number, String title, String instruction, int page, List<PageLine> lines) {

    // A title or an instruction that the book does not give is empty.
    ExerciseBlock {
        lines = List.copyOf(lines);
    }
}
