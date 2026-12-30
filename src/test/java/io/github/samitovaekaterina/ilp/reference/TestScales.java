package io.github.samitovaekaterina.ilp.reference;

import io.github.samitovaekaterina.ilp.reference.model.ExerciseTypeScale;
import io.github.samitovaekaterina.ilp.reference.model.Language;
import io.github.samitovaekaterina.ilp.reference.model.RecognitionPurpose;
import io.github.samitovaekaterina.ilp.reference.model.RecognitionWord;
import io.github.samitovaekaterina.ilp.reference.model.Scale;
import io.github.samitovaekaterina.ilp.reference.repository.ExerciseTypeScaleRepository;
import io.github.samitovaekaterina.ilp.reference.repository.RecognitionWordRepository;
import io.github.samitovaekaterina.ilp.reference.repository.ScaleRepository;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.test.util.ReflectionTestUtils;

/** The scales, the scales of types and the words of scales held in memory: for fast tests. */
public final class TestScales {

    private TestScales() {}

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
