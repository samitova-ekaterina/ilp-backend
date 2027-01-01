package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.List;

/** What is read inside an exercise, and the lines left out of it. */
record ExerciseBody(
        String instruction,
        List<String> wordBank,
        List<String> commonOptions,
        List<ExerciseItem> items,
        List<PageLine> unread,
        List<PageLine> notes) {

    // An instruction that the book does not give is empty; notes are lines set smaller than the items.
    ExerciseBody {
        wordBank = List.copyOf(wordBank);
        commonOptions = List.copyOf(commonOptions);
        items = List.copyOf(items);
        unread = List.copyOf(unread);
        notes = List.copyOf(notes);
    }

    // The last item takes more lines than any other, so a part of them may belong to something else.
    boolean hasALongTail() {
        int longest = items.stream()
                .limit(Math.max(0, items.size() - 1))
                .mapToInt(ExerciseItem::lines)
                .max()
                .orElse(Integer.MAX_VALUE);
        return !items.isEmpty() && items.getLast().lines() > longest;
    }
}
