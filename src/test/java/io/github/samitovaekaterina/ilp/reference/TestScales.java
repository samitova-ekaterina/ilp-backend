package io.github.samitovaekaterina.ilp.reference;

import io.github.samitovaekaterina.ilp.reference.model.ExerciseTypeScale;
import io.github.samitovaekaterina.ilp.reference.model.Language;
import io.github.samitovaekaterina.ilp.reference.model.RecognitionPurpose;
import io.github.samitovaekaterina.ilp.reference.model.RecognitionWord;
import io.github.samitovaekaterina.ilp.reference.model.Scale;
import io.github.samitovaekaterina.ilp.reference.repository.ExerciseTypeScaleRepository;
import io.github.samitovaekaterina.ilp.reference.repository.RecognitionWordRepository;
import io.github.samitovaekaterina.ilp.reference.repository.ScaleRepository;
import io.github.samitovaekaterina.ilp.reference.service.ScaleInfo;
import io.github.samitovaekaterina.ilp.reference.service.ScaleWords;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.springframework.test.util.ReflectionTestUtils;

/** The scales, the scales of types and the words of scales held in memory: for fast tests. */
public final class TestScales {

    // The accepted scales of the types; the test of the tables compares the database with them and with the words.
    public static final Map<String, Set<String>> SCALES_OF_TYPES = Map.ofEntries(
            Map.entry("spoken_answer", Set.of("speech")),
            Map.entry("single_choice", Set.of("vocabulary")),
            Map.entry("multiple_choice", Set.of("vocabulary")),
            Map.entry("inline_choice", Set.of("vocabulary")),
            Map.entry("matching", Set.of("vocabulary")),
            Map.entry("grouping", Set.of("vocabulary")),
            Map.entry("gap_bank", Set.of("vocabulary")),
            Map.entry("image_labels_bank", Set.of("vocabulary")),
            Map.entry("hotspot", Set.of("vocabulary")),
            Map.entry("word_search", Set.of("vocabulary")),
            Map.entry("true_false", Set.of("vocabulary")),
            Map.entry("ordering", Set.of("vocabulary")),
            Map.entry("drawing", Set.of("vocabulary")),
            Map.entry("composite", Set.of("vocabulary")),
            Map.entry("composite_reviewed", Set.of("vocabulary")),
            Map.entry("mark_in_text", Set.of("vocabulary")),
            Map.entry("gap_bank_typed", Set.of("vocabulary", "writing")),
            Map.entry("image_labels_bank_typed", Set.of("vocabulary", "writing")),
            Map.entry("grouping_typed", Set.of("vocabulary", "writing")),
            Map.entry("single_choice_typed", Set.of("vocabulary", "writing")),
            Map.entry("inline_choice_typed", Set.of("vocabulary", "writing")),
            Map.entry("multiple_choice_typed", Set.of("vocabulary", "writing")),
            Map.entry("matching_typed", Set.of("vocabulary", "writing")),
            Map.entry("gap_no_bank", Set.of("vocabulary", "writing")),
            Map.entry("word", Set.of("vocabulary", "writing")),
            Map.entry("word_list", Set.of("vocabulary", "writing")),
            Map.entry("image_labels_no_bank", Set.of("vocabulary", "writing")),
            Map.entry("table_completion", Set.of("vocabulary", "writing")),
            Map.entry("diagram_completion", Set.of("vocabulary", "writing")),
            Map.entry("crossword", Set.of("vocabulary", "writing")),
            Map.entry("replace_marked", Set.of("vocabulary", "writing")),
            Map.entry("free_text", Set.of("writing")),
            Map.entry("find_and_correct", Set.of("grammar", "writing")),
            Map.entry("sentence_transformation", Set.of("grammar", "writing")));

    // The six English words that name a scale, each with its scale.
    public static final Map<String, String> ENGLISH_WORDS_THAT_NAME_A_SCALE = Map.ofEntries(
            Map.entry("grammar", "grammar"),
            Map.entry("vocabulary", "vocabulary"),
            Map.entry("writing", "writing"),
            Map.entry("spelling", "writing"),
            Map.entry("speaking", "speech"),
            Map.entry("pronunciation", "speech"));

    // The 55 English words that name a grammatical construction; they add grammar and have no scale of their own.
    public static final List<String> ENGLISH_WORDS_OF_CONSTRUCTIONS = List.of(
            "tense",
            "past simple",
            "simple past",
            "present simple",
            "simple present",
            "present perfect",
            "past perfect",
            "continuous",
            "progressive",
            "future",
            "gerund",
            "infinitive",
            "participle",
            "passive",
            "conditional",
            "modal",
            "negative",
            "question form",
            "correct form",
            "form of the verb",
            "in brackets",
            "in parentheses",
            "plural",
            "singular",
            "comparative",
            "superlative",
            "article",
            "preposition",
            "pronoun",
            "verb",
            "noun",
            "adjective",
            "adverb",
            "subject",
            "object",
            "clause",
            "phrase",
            "possessive",
            "reported speech",
            "indirect speech",
            "to questions",
            "yes/no questions",
            "wh questions",
            "wh-questions",
            "make questions",
            "verbs",
            "nouns",
            "adjectives",
            "adverbs",
            "subjects",
            "objects",
            "clauses",
            "phrases",
            "prepositions",
            "pronouns");

    private static final List<String> CODES = List.of("grammar", "vocabulary", "writing", "speech");

    private TestScales() {}

    /** A scale as other modules know it; the numbers of the rows are those of a fast test, not of the database. */
    public static ScaleInfo info(String code) {
        if (!CODES.contains(code)) {
            throw new IllegalArgumentException("No such scale: " + code);
        }
        return new ScaleInfo(CODES.indexOf(code) + 1L, code);
    }

    public static List<ScaleInfo> allScales() {
        return CODES.stream().map(TestScales::info).toList();
    }

    /** The scales the accepted table gives to a type of the catalogue. */
    public static Set<ScaleInfo> scalesOfType(String typeCode) {
        return SCALES_OF_TYPES.get(typeCode).stream().map(TestScales::info).collect(Collectors.toUnmodifiableSet());
    }

    /** The English words of the scales as the service of the scales gives them. */
    public static ScaleWords englishWords() {
        return new ScaleWords(
                ENGLISH_WORDS_THAT_NAME_A_SCALE.entrySet().stream()
                        .collect(Collectors.toMap(Map.Entry::getKey, word -> info(word.getValue()))),
                Set.copyOf(ENGLISH_WORDS_OF_CONSTRUCTIONS));
    }

    /** A language without words of the scales, as Russian is now. */
    public static ScaleWords noWords() {
        return new ScaleWords(Map.of(), Set.of());
    }

    // The classes of the tables have no setters on purpose, so a fast test fills their fields directly.
    public static Scale scale(long id, String code) {
        Scale scale = new Scale() {};
        ReflectionTestUtils.setField(scale, "id", id);
        ReflectionTestUtils.setField(scale, "code", code);
        return scale;
    }

    public static ExerciseTypeScale scaleOfType(long exerciseTypeId, Scale scale) {
        ExerciseTypeScale row = new ExerciseTypeScale() {};
        ReflectionTestUtils.setField(row, "id", new ExerciseTypeScale.Key(exerciseTypeId, scale.getId()));
        ReflectionTestUtils.setField(row, "scale", scale);
        return row;
    }

    /** A word of a language; the scale is given only to a word that names one. */
    public static RecognitionWord word(Language language, RecognitionPurpose purpose, String phrase, Scale scale) {
        RecognitionWord word = new RecognitionWord() {};
        ReflectionTestUtils.setField(word, "language", language);
        ReflectionTestUtils.setField(word, "purpose", purpose);
        ReflectionTestUtils.setField(word, "phrase", phrase);
        ReflectionTestUtils.setField(word, "scale", scale);
        return word;
    }

    /** A repository that holds the given scales in memory and tells each reading by the name of its method. */
    public static ScaleRepository scales(Consumer<String> readings, Scale... scales) {
        return () -> {
            readings.accept("findAll");
            return List.of(scales);
        };
    }

    /** The same for the scales of the types of exercises. */
    public static ExerciseTypeScaleRepository scalesOfTypes(Consumer<String> readings, ExerciseTypeScale... rows) {
        return () -> {
            readings.accept("findAllWithScales");
            return List.of(rows);
        };
    }

    /** The same for the words; it chooses them by the language and the purposes as the query of the database does. */
    public static RecognitionWordRepository words(Consumer<String> readings, RecognitionWord... words) {
        return new RecognitionWordRepository() {
            @Override
            public List<RecognitionWord> findAll() {
                readings.accept("findAll");
                return List.of(words);
            }

            @Override
            public List<RecognitionWord> findWithScalesByLanguageAndPurposes(
                    Long languageId, Collection<RecognitionPurpose> purposes) {
                readings.accept("findWithScalesByLanguageAndPurposes");
                return List.of(words).stream()
                        .filter(word -> languageId.equals(word.getLanguage().getId()))
                        .filter(word -> purposes.contains(word.getPurpose()))
                        .toList();
            }
        };
    }
}
