package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.List;

/** An exercise of a document: its heading, its lines, what was read in them and its answers. */
record ExerciseBlock(
        String number, String title, int page, List<PageLine> lines, ExerciseBody body, KeyPart key, boolean isCutOff) {

    // A title that the book does not give is empty. Cut off: the numbers start again after the bold line that ended it.
    ExerciseBlock {
        lines = List.copyOf(lines);
    }

    ExerciseBlock with(KeyPart answers) {
        return new ExerciseBlock(number, title, page, lines, body, answers, isCutOff);
    }

    ExerciseLayout layout() {
        return ExerciseLayout.of(body);
    }

    // The items that the key gives no answer to, by their numbers.
    List<Integer> itemsWithoutAnAnswer() {
        List<Integer> answered =
                key.answers().stream().map(ExerciseAnswer::number).toList();
        return body.items().stream()
                .map(ExerciseItem::number)
                .filter(number -> !answered.contains(number))
                .toList();
    }

    List<ExerciseAnswer> answersWithoutAnItem() {
        List<Integer> items = body.items().stream().map(ExerciseItem::number).toList();
        return key.answers().stream()
                .filter(answer -> !items.contains(answer.number()))
                .toList();
    }
}
