package io.github.samitovaekaterina.ilp.materials.parsing.core;

import java.util.List;

/** How an exercise is laid out on its page, by what stands in it and not by its words. */
enum ExerciseLayout {
    QUESTION_WITH_OPTIONS,
    TWO_COLUMNS,
    TEXT_WITH_GAPS,
    SENTENCES,
    UNKNOWN;

    static ExerciseLayout of(ExerciseBody body) {
        List<ExerciseItem> items = body.items();
        long withOptions =
                items.stream().filter(item -> !item.options().isEmpty()).count();
        long withGaps = items.stream().filter(ExerciseItem::hasAGap).count();
        boolean common = !body.commonOptions().isEmpty();
        if (items.isEmpty()) {
            return UNKNOWN;
        }
        if (isMost(withOptions, items)) {
            return QUESTION_WITH_OPTIONS;
        }
        if (common) {
            return TWO_COLUMNS;
        }
        if (isMost(withGaps, items)) {
            return TEXT_WITH_GAPS;
        }
        return withOptions == 0 && withGaps == 0 ? SENTENCES : UNKNOWN;
    }

    private static boolean isMost(long some, List<ExerciseItem> items) {
        return some * 2 > items.size();
    }
}
