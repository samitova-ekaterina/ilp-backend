package io.github.samitovaekaterina.ilp.materials.parsing.core;

import io.github.samitovaekaterina.ilp.common.text.PhraseMatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Finds which part of an answer section answers which of the exercises before it. */
final class AnswerKey {

    // With more exercises or parts than this nothing is matched, so that the work stays small.
    private static final int MOST = 1000;

    private final List<ExerciseBlock> exercises;
    private final List<KeyPart> parts;
    private final List<String> titlesOfExercises;
    private final List<String> titlesOfParts;
    private final List<String> numbersOfExercises;
    private final List<String> numbersOfParts;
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
        this.numbersOfExercises =
                exercises.stream().map(exercise -> anyCase(exercise.number())).toList();
        this.numbersOfParts = parts.stream().map(part -> anyCase(part.number())).toList();
        this.exercisesWithTheNumber =
                numbersOfExercises.stream().collect(Collectors.groupingBy(number -> number, Collectors.counting()));
        this.partsWithTheNumber =
                numbersOfParts.stream().collect(Collectors.groupingBy(number -> number, Collectors.counting()));
    }

    /**
     * Gives every exercise the place of its part or -1, and nothing when there are too many. Both sides go in the
     * same order, so the longest common ones are looked for. A pair that all of them hold is taken. So is a pair in
     * any order when neither side has another.
     */
    static List<Integer> partsFor(List<ExerciseBlock> exercises, List<KeyPart> parts) {
        if (Math.max(exercises.size(), parts.size()) > MOST) {
            return List.of();
        }
        return new AnswerKey(exercises, parts).surePairs();
    }

    private List<Integer> surePairs() {
        int[][] before = longestOrders(1);
        int[][] after = longestOrders(-1);
        int longest = before[exercises.size()][parts.size()];
        // How many pairs may stand at each place of the order, and the part and the place of one pair of each exercise.
        int[] atThePlace = new int[longest + 1];
        int[][] found = new int[exercises.size() + 1][2];
        for (int exercise = 1; exercise <= exercises.size(); exercise++) {
            for (int part = 1; part <= parts.size(); part++) {
                int place = before[exercise - 1][part - 1] + 1;
                if (areNamedAlike(exercise, part) && place + after[exercise + 1][part + 1] == longest) {
                    atThePlace[place]++;
                    found[exercise] = new int[] {part, place};
                }
            }
        }
        int[] partOf = onlyPairs();
        List<Integer> sure = new ArrayList<>();
        for (int exercise = 1; exercise <= exercises.size(); exercise++) {
            if (partOf[exercise] == 0 && atThePlace[found[exercise][1]] == 1) {
                partOf[exercise] = found[exercise][0];
            }
            sure.add(partOf[exercise] - 1);
        }
        return sure;
    }

    // The part of each exercise when neither of the two may be paired with another one, and zero when there is none.
    private int[] onlyPairs() {
        int[] partOf = new int[exercises.size() + 1];
        int[] ofThePart = new int[parts.size() + 1];
        for (int exercise = 1; exercise <= exercises.size(); exercise++) {
            int ofTheExercise = 0;
            for (int part = 1; part <= parts.size(); part++) {
                if (areNamedAlike(exercise, part)) {
                    ofTheExercise++;
                    ofThePart[part]++;
                    partOf[exercise] = part;
                }
            }
            partOf[exercise] = ofTheExercise == 1 ? partOf[exercise] : 0;
        }
        return IntStream.of(partOf).map(part -> ofThePart[part] == 1 ? part : 0).toArray();
    }

    // The length of the longest common order up to each pair: from the start with the step 1, from the end with -1.
    private int[][] longestOrders(int step) {
        int[][] orders = new int[exercises.size() + 2][parts.size() + 2];
        for (int exercise = step == 1 ? 1 : exercises.size();
                exercise > 0 && exercise <= exercises.size();
                exercise += step) {
            for (int part = step == 1 ? 1 : parts.size(); part > 0 && part <= parts.size(); part += step) {
                int pair = areNamedAlike(exercise, part) ? orders[exercise - step][part - step] + 1 : 0;
                orders[exercise][part] =
                        Math.max(pair, Math.max(orders[exercise - step][part], orders[exercise][part - step]));
            }
        }
        return orders;
    }

    static String anyCase(String number) {
        return number.toLowerCase(Locale.ROOT);
    }

    // The title is asked only when the number alone does not name one exercise.
    private boolean areNamedAlike(int exercise, int part) {
        String number = numbersOfExercises.get(exercise - 1);
        if (!number.equals(numbersOfParts.get(part - 1))) {
            return false;
        }
        boolean theOnly = exercisesWithTheNumber.get(number) == 1 && partsWithTheNumber.get(number) == 1;
        String title = titlesOfExercises.get(exercise - 1);
        String other = titlesOfParts.get(part - 1);
        return theOnly || title.isEmpty() || other.isEmpty() || title.equals(other);
    }
}
