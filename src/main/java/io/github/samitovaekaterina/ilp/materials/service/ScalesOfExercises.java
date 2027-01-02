package io.github.samitovaekaterina.ilp.materials.service;

import io.github.samitovaekaterina.ilp.materials.model.Exercise;
import io.github.samitovaekaterina.ilp.materials.model.TaskRow;
import io.github.samitovaekaterina.ilp.materials.service.ExerciseForScales.Item;
import io.github.samitovaekaterina.ilp.reference.service.ScaleInfo;
import io.github.samitovaekaterina.ilp.reference.service.ScaleService;
import io.github.samitovaekaterina.ilp.reference.service.ScaleWords;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Tells the scales of exercises that are approved together: the catalogue is read once for all of them. */
@Component
class ScalesOfExercises {

    private final ScaleService scales;

    ScalesOfExercises(ScaleService scales) {
        this.scales = scales;
    }

    /** Reads the catalogue for the exercises of one material, whose language tells the words. */
    Catalogue ofLanguage(Long languageId) {
        return new Catalogue(scales.findAll(), scales.findScalesByExerciseTypeId(), scales.findScaleWords(languageId));
    }

    /** The scales, those of every type and the words of one language, as they were read. */
    record Catalogue(Collection<ScaleInfo> scales, Map<Long, Set<ScaleInfo>> byType, ScaleWords words) {

        /** Gives the scales of an exercise. Expects an exercise with a type, whose code is given too. */
        Set<ScaleInfo> of(Exercise exercise, String typeCode, List<TaskRow> tasks) {
            // By the number of the type of this very exercise: the scales of another type are as likely to be read.
            Set<ScaleInfo> ofType = byType.getOrDefault(exercise.getExerciseTypeId(), Set.of());
            return ExerciseScaleRule.scalesOf(
                    new ExerciseForScales(
                            typeCode,
                            exercise.getHeading().title(),
                            exercise.getHeading().instruction(),
                            tasks.stream()
                                    .map(task -> new Item(task.text(), keysOf(typeCode, task)))
                                    .toList(),
                            wordsOf(exercise.getSharedBody())),
                    new ScaleReference(scales, ofType, words));
        }

        // Only this type is known to keep words in its key: in a choice the key holds the labels of the options.
        private static List<List<String>> keysOf(String typeCode, TaskRow task) {
            return BankAnswerRule.TYPE.equals(typeCode) ? BankAnswerRule.keysOf(task.body()) : List.of();
        }

        private static List<String> wordsOf(Map<String, Object> sharedBody) {
            return BankAnswerRule.wordsOf(sharedBody).toList();
        }
    }
}
