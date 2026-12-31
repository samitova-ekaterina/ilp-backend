package io.github.samitovaekaterina.ilp.materials.service;

import java.util.List;
import java.util.Objects;

/** What the rule of scales reads of an exercise; the title is null when the document gives none. */
public record ExerciseForScales(
        String typeCode, String title, String instruction, List<Item> items, List<String> wordBank) {

    public ExerciseForScales {
        Objects.requireNonNull(instruction);
        items = List.copyOf(items);
        wordBank = List.copyOf(wordBank);
    }

    /** A task: its text and, for each place to answer, the answers the key accepts, in words. */
    public record Item(String text, List<List<String>> keys) {

        public Item {
            Objects.requireNonNull(text);
            keys = keys.stream().map(List::copyOf).toList();
        }
    }
}
