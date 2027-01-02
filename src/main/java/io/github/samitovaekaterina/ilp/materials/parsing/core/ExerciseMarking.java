package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.common.text.PhraseMatcher;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** How a book marks the start of an exercise: a word, a number and what may stand around them. */
record ExerciseMarking(List<String> words, boolean sectionNumberBefore, boolean letterInNumber, Set<After> after) {

    /** What stands in the heading after the number of the exercise. */
    enum After {
        TITLE_AFTER_A_HYPHEN,
        TEXT_AFTER_A_COLON,
        END_OF_THE_LINE
    }

    // The word stands in bold or in a larger font; another way of marking is new data and not new code.
    ExerciseMarking {
        if (words.stream().allMatch(word -> PhraseMatcher.normalized(word).isEmpty())) {
            throw new IllegalArgumentException("A marking of exercises has no word");
        }
        words = List.copyOf(words);
        after = Set.copyOf(after);
    }

    // The marking of the three books of the check files: all that one of them does is allowed.
    static ExerciseMarking wordWithNumber(Collection<String> words) {
        return new ExerciseMarking(List.copyOf(words), true, true, EnumSet.allOf(After.class));
    }
}
