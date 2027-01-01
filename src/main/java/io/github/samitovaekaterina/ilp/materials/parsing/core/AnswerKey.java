package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.common.text.PhraseMatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** Finds which part of an answer section answers which of the exercises before it. */
final class AnswerKey {

    // With more exercises or parts than this nothing is matched, so that the work stays small.
    private static final int MOST = 1000;

    private final List<ExerciseBlock> exercises;
    private final List<KeyPart> parts;
    private final List<String> titlesOfExercises;
    private final List<String> titlesOfParts;
    private final Map<String, Long> exercisesWithTheNumber;
    private final Map<String, Long> partsWithTheNumber;

    private AnswerKey(List<ExerciseBlock> exercises, List<KeyPart> parts) {
        this.exercises = exercises;
        this.parts = parts;
        this.titlesOfExercises = exercises.stream()
                .map(exercise -> PhraseMatcher.normalized(exercise.title()))
                .toList();
        this.titlesOfParts = parts.stream()
                .map(part -> PhraseMatcher.normalized(part.title()))
                .toList();
        this.exercisesWithTheNumber = exercises.stream()
                .collect(Collectors.groupingBy(exercise -> anyCase(exercise.number()), Collectors.counting()));
        this.partsWithTheNumber =
                parts.stream().collect(Collectors.groupingBy(part -> anyCase(part.number()), Collectors.counting()));
    }

    /**
     * Gives every exercise the place of its part or -1, and nothing when there are too many. Both sides go in the
     * same order, so the longest common one is looked for. A pair is taken when neither side has another in it.
     */
    static List<Integer> partsFor(List<ExerciseBlock> exercises, List<KeyPart> parts) {
        if (Math.max(exercises.size(), parts.size()) > MOST) {
            return List.of();
        }
        return new AnswerKey(exercises, parts).surePairs();
    }

    private List<Integer> surePairs() {
        int[][] before = new int[exercises.size() + 2][parts.size() + 2];
        int[][] after = new int[exercises.size() + 2][parts.size() + 2];
        for (int exercise = 1; exercise <= exercises.size(); exercise++) {
            for (int part = 1; part <= parts.size(); part++) {
                int pair = areNamedAlike(exercise, part) ? before[exercise - 1][part - 1] + 1 : 0;
                before[exercise][part] =
                        Math.max(pair, Math.max(before[exercise - 1][part], before[exercise][part - 1]));
            }
        }
        for (int exercise = exercises.size(); exercise > 0; exercise--) {
            for (int part = parts.size(); part > 0; part--) {
                int pair = areNamedAlike(exercise, part) ? after[exercise + 1][part + 1] + 1 : 0;
                after[exercise][part] = Math.max(pair, Math.max(after[exercise + 1][part], after[exercise][part + 1]));
            }
        }
        int longest = before[exercises.size()][parts.size()];
        List<Integer> pairs = new ArrayList<>();
        int[] exercisesOfThePart = new int[parts.size() + 1];
        for (int exercise = 1; exercise <= exercises.size(); exercise++) {
            List<Integer> found = new ArrayList<>();
            for (int part = 1; part <= parts.size(); part++) {
                boolean inTheOrder = before[exercise - 1][part - 1] + 1 + after[exercise + 1][part + 1] == longest;
                if (inTheOrder && areNamedAlike(exercise, part)) {
                    found.add(part);
                    exercisesOfThePart[part]++;
                }
            }
            pairs.add(found.size() == 1 ? found.getFirst() : 0);
        }
        return pairs.stream()
                .map(part -> exercisesOfThePart[part] == 1 ? part - 1 : -1)
                .toList();
    }

    private static String anyCase(String number) {
        return number.toLowerCase(Locale.ROOT);
    }

    // The title is asked only when the number alone does not name one exercise.
    private boolean areNamedAlike(int exercise, int part) {
        ExerciseBlock block = exercises.get(exercise - 1);
        KeyPart answers = parts.get(part - 1);
        if (!block.number().equalsIgnoreCase(answers.number())) {
            return false;
        }
        boolean theOnly = exercisesWithTheNumber.get(anyCase(block.number())) == 1
                && partsWithTheNumber.get(anyCase(answers.number())) == 1;
        boolean untitled = block.title().isEmpty() || answers.title().isEmpty();
        return theOnly || untitled || titlesOfExercises.get(exercise - 1).equals(titlesOfParts.get(part - 1));
    }
}
