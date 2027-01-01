package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.List;

/** An exercise of a document with its number, title and page as printed and all its lines, the heading first. */
record ExerciseBlock(String number, String title, int page, List<PageLine> lines) {

    // A title that the book does not give is empty.
    ExerciseBlock {
        lines = List.copyOf(lines);
    }
}
