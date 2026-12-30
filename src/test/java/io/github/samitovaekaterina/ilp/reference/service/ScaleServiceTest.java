package io.github.samitovaekaterina.ilp.reference.service;

import static io.github.samitovaekaterina.ilp.reference.TestLanguages.language;
import static io.github.samitovaekaterina.ilp.reference.TestScales.scale;
import static io.github.samitovaekaterina.ilp.reference.TestScales.scaleOfType;
import static io.github.samitovaekaterina.ilp.reference.TestScales.word;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.reference.TestScales;
import io.github.samitovaekaterina.ilp.reference.model.Language;
import io.github.samitovaekaterina.ilp.reference.model.RecognitionPurpose;
import io.github.samitovaekaterina.ilp.reference.model.Scale;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ScaleServiceTest {

    private static final long GAPS = 7;
    private static final long TYPED_GAPS = 8;
    private static final long FREE_TEXT = 9;

    private final Scale vocabulary = scale(1, "vocabulary");
    private final Scale grammar = scale(2, "grammar");
    private final Scale writing = scale(3, "writing");
    private final Language english = language(1, "en", "English");
    private final Language russian = language(2, "ru", "Russian");

    private final List<String> readings = new ArrayList<>();

    private final ScaleService service = new ScaleService(
            TestScales.scales(readings::add, vocabulary, grammar, writing),
            TestScales.scalesOfTypes(
                    readings::add,
                    scaleOfType(GAPS, vocabulary),
                    scaleOfType(TYPED_GAPS, vocabulary),
                    scaleOfType(TYPED_GAPS, writing),
                    scaleOfType(FREE_TEXT, writing)),
            TestScales.words(
                    readings::add,
                    word(english, RecognitionPurpose.SCALE_NAMED, "grammar", grammar),
                    word(english, RecognitionPurpose.SCALE_NAMED, "spelling", writing),
                    word(english, RecognitionPurpose.GRAMMAR_CONSTRUCTION, "past simple", null),
                    word(english, RecognitionPurpose.GRAMMAR_CONSTRUCTION, "gerund", null),
                    word(english, RecognitionPurpose.EXERCISE_START, "exercise", null),
                    word(russian, RecognitionPurpose.SCALE_NAMED, "грамматика", grammar),
                    word(russian, RecognitionPurpose.GRAMMAR_CONSTRUCTION, "падеж", null)));

    @Test
    void anotherModuleGetsEveryScaleWithItsRowNumberAndItsCode() {
        assertThat(service.findAll())
                .containsExactly(
                        new ScaleInfo(1L, "vocabulary"), new ScaleInfo(2L, "grammar"), new ScaleInfo(3L, "writing"));
        assertThat(readings).containsExactly("findAll");
    }

    @Test
    void theScalesOfEveryTypeComeByTheRowNumberOfTheTypeInOneReading() {
        assertThat(service.findScalesByExerciseTypeId())
                .isEqualTo(Map.of(
                        GAPS, Set.of(new ScaleInfo(1L, "vocabulary")),
                        TYPED_GAPS, Set.of(new ScaleInfo(1L, "vocabulary"), new ScaleInfo(3L, "writing")),
                        FREE_TEXT, Set.of(new ScaleInfo(3L, "writing"))));
        assertThat(readings).containsExactly("findAllWithScales");
    }

    @Test
    void theWordsOfALanguageComeInOneReadingEachKindApartAndWithoutTheWordsOfParsing() {
        assertThat(service.findScaleWords(1L))
                .isEqualTo(new ScaleWords(
                        Map.of("grammar", new ScaleInfo(2L, "grammar"), "spelling", new ScaleInfo(3L, "writing")),
                        Set.of("past simple", "gerund")));
        assertThat(readings).containsExactly("findWithScalesByLanguageAndPurposes");
    }

    @Test
    void theWordsOfAnotherLanguageAreItsOwnAndALanguageWithoutWordsHasNone() {
        assertThat(service.findScaleWords(2L))
                .isEqualTo(new ScaleWords(Map.of("грамматика", new ScaleInfo(2L, "grammar")), Set.of("падеж")));
        assertThat(service.findScaleWords(99L)).isEqualTo(new ScaleWords(Map.of(), Set.of()));
    }

    @Test
    void whatIsGivenCannotBeChanged() {
        Map<Long, Set<ScaleInfo>> ofTypes = service.findScalesByExerciseTypeId();
        ScaleWords words = service.findScaleWords(1L);
        ScaleInfo speech = new ScaleInfo(4L, "speech");
        List<ScaleInfo> all = service.findAll();

        assertThatThrownBy(() -> all.add(speech)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> ofTypes.put(FREE_TEXT, Set.of())).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> ofTypes.get(GAPS).add(speech)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> words.namingAScale().put("speaking", speech))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> words.namingAConstruction().add("tense"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void theWordsKeepNoTieToWhatTheyWereMadeOf() {
        Map<String, ScaleInfo> naming = new HashMap<>(Map.of("grammar", new ScaleInfo(2L, "grammar")));
        Set<String> constructions = new HashSet<>(Set.of("gerund"));
        ScaleWords words = new ScaleWords(naming, constructions);

        naming.clear();
        constructions.clear();

        assertThat(words.namingAScale()).containsOnlyKeys("grammar");
        assertThat(words.namingAConstruction()).containsExactly("gerund");
    }
}
