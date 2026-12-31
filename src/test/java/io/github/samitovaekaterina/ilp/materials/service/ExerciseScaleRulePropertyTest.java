package io.github.samitovaekaterina.ilp.materials.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.materials.service.ExerciseForScales.Item;
import io.github.samitovaekaterina.ilp.reference.TestScales;
import io.github.samitovaekaterina.ilp.reference.service.ScaleInfo;
import io.github.samitovaekaterina.ilp.reference.service.ScaleWords;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ExerciseScaleRulePropertyTest {

    // The same seed gives the same exercises, so a failing case is repeated by its number.
    private static final long SEED = 20261231L;

    private static final int CASES = 3000;

    private static final List<String> TYPES =
            TestScales.SCALES_OF_TYPES.keySet().stream().sorted().toList();

    // Words of the scales and of the constructions among plain words, signs and letters of another language.
    private static final String[] WORDS = {
        "Complete",
        "the",
        "sentences",
        "with",
        "a",
        "verb",
        "VERBS",
        "gerund",
        "or",
        "infinitive",
        "grammar",
        "Vocabulary",
        "spelling",
        "speaking",
        "pronunciation",
        "writing",
        "correct form",
        "yes/no questions",
        "wh-questions",
        "questions",
        "past",
        "simple",
        "tense",
        "who’s",
        "(like)",
        "(big / small)",
        "(",
        ")",
        "?",
        ".",
        "+",
        "’",
        "падеж",
        "ﬁll",
        "in",
        "",
        " "
    };

    @Test
    void theSetOfScalesIsNotEmptyForAnyTypeAndAnyInstruction() {
        Random random = new Random(SEED);
        for (int number = 0; number < CASES; number++) {
            ExerciseForScales exercise = exerciseFrom(random);

            Set<ScaleInfo> scales =
                    ExerciseScaleRule.scalesOf(exercise, reference(exercise, TestScales.englishWords()));

            assertThat(scales)
                    .as("seed %d, case %d: %s", SEED, number, exercise)
                    .isNotEmpty()
                    .isSubsetOf(TestScales.allScales());
        }
    }

    @Test
    void withoutWordsOfTheLanguageNoScaleOfTheTypeIsLostAndOnlyGrammarIsAdded() {
        Random random = new Random(SEED);
        for (int number = 0; number < CASES; number++) {
            ExerciseForScales exercise = exerciseFrom(random);
            Set<ScaleInfo> ofType = TestScales.scalesOfType(exercise.typeCode());

            Set<ScaleInfo> scales = ExerciseScaleRule.scalesOf(exercise, reference(exercise, TestScales.noWords()));

            assertThat(scales)
                    .as("seed %d, case %d: %s", SEED, number, exercise)
                    .containsAll(ofType);
            assertThat(scales.stream().filter(scale -> !ofType.contains(scale)))
                    .as("seed %d, case %d: %s", SEED, number, exercise)
                    .allMatch(scale -> scale.code().equals(ExerciseScaleRule.GRAMMAR));
        }
    }

    private static ScaleReference reference(ExerciseForScales exercise, ScaleWords words) {
        return new ScaleReference(TestScales.allScales(), TestScales.scalesOfType(exercise.typeCode()), words);
    }

    private static ExerciseForScales exerciseFrom(Random random) {
        List<Item> items = new ArrayList<>();
        for (int i = random.nextInt(4); i > 0; i--) {
            List<List<String>> keys = new ArrayList<>();
            for (int place = random.nextInt(3); place > 0; place--) {
                keys.add(wordsFrom(random, random.nextInt(3)));
            }
            items.add(new Item(textFrom(random, random.nextInt(8)), keys));
        }
        return new ExerciseForScales(
                TYPES.get(random.nextInt(TYPES.size())),
                random.nextBoolean() ? null : textFrom(random, random.nextInt(5)),
                textFrom(random, random.nextInt(12)),
                items,
                wordsFrom(random, random.nextInt(4)));
    }

    private static List<String> wordsFrom(Random random, int count) {
        List<String> words = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            words.add(WORDS[random.nextInt(WORDS.length)]);
        }
        return words;
    }

    private static String textFrom(Random random, int count) {
        return String.join(" ", wordsFrom(random, count));
    }
}
