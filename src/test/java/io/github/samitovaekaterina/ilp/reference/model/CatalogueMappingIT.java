package io.github.samitovaekaterina.ilp.reference.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.reference.repository.ExerciseTypeRepository;
import io.github.samitovaekaterina.ilp.reference.repository.FlagReasonRepository;
import io.github.samitovaekaterina.ilp.reference.repository.RecognitionWordRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** What the classes read is compared with the rows themselves, so a new row of the catalogue breaks no test. */
class CatalogueMappingIT extends IntegrationTestBase {

    // As the JSON columns are read: with rounded fractions a loss would be on both sides and stay unseen.
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    @Autowired
    private ExerciseTypeRepository exerciseTypes;

    @Autowired
    private FlagReasonRepository flagReasons;

    @Autowired
    private RecognitionWordRepository recognitionWords;

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void everyExerciseTypeIsReadWithItsFeaturesAndItsSchema() {
        List<ExerciseType> types = exerciseTypes.findAll();

        assertThat(types).isNotEmpty();
        assertThat(types.stream().collect(Collectors.toMap(ExerciseType::getCode, ExerciseType::getName)))
                .isEqualTo(storedByCode("SELECT code, name AS value FROM core.exercise_type", Function.identity()));
        assertThat(types.stream()
                        .collect(Collectors.toMap(ExerciseType::getCode, ExerciseType::getRecognitionFeatures)))
                .isEqualTo(storedByCode(
                        "SELECT code, recognition_features::text AS value FROM core.exercise_type",
                        CatalogueMappingIT::asMap));
        assertThat(types.stream().collect(Collectors.toMap(ExerciseType::getCode, ExerciseType::getBodySchema)))
                .isEqualTo(storedByCode(
                        "SELECT code, body_schema::text AS value FROM core.exercise_type", CatalogueMappingIT::asMap));
    }

    @Test
    void theFeaturesAndTheSchemaOfATypeCannotBeChangedInMemory() {
        ExerciseType type = exerciseTypes.findAll().getFirst();
        Map<?, ?> features = type.getRecognitionFeatures();
        Map<?, ?> sections = (Map<?, ?>) type.getBodySchema().get("properties");

        assertThatThrownBy(features::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(sections::clear).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void everyReasonOfAFlagIsRead() {
        List<FlagReason> reasons = flagReasons.findAll();

        assertThat(reasons).isNotEmpty();
        assertThat(reasons.stream().collect(Collectors.toMap(FlagReason::getCode, FlagReason::getName)))
                .isEqualTo(storedByCode("SELECT code, name AS value FROM core.flag_reason", Function.identity()));
    }

    @Test
    void everyRecognitionWordIsReadWithItsLanguageAndItsPurpose() {
        List<String> read = recognitionWords.findAll().stream()
                .map(word ->
                        word.getLanguage().getId() + " " + word.getPurpose().getWord() + " " + word.getPhrase())
                .toList();

        assertThat(read)
                .isNotEmpty()
                .containsExactlyInAnyOrderElementsOf(asOwner()
                        .queryForList(
                                "SELECT language_id || ' ' || purpose || ' ' || phrase FROM core.recognition_word",
                                String.class));
    }

    @Test
    void aChangedRowOfTheCatalogueDoesNotReachTheDatabase() {
        List<String> before = catalogue();

        // The classes have no way to change a row, so the test changes the fields directly.
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            exerciseTypes
                    .findAll()
                    .forEach(type -> ReflectionTestUtils.setField(type, "bodySchema", Map.of("type", "changed")));
            flagReasons.findAll().forEach(reason -> ReflectionTestUtils.setField(reason, "name", "changed"));
            recognitionWords.findAll().forEach(word -> ReflectionTestUtils.setField(word, "phrase", "changed"));
            entityManager.flush();
        });

        assertThat(catalogue()).isNotEmpty().isEqualTo(before).doesNotContain("changed");
    }

    private static List<String> catalogue() {
        return asOwner().queryForList("""
                SELECT body_schema::text FROM core.exercise_type
                UNION ALL SELECT name FROM core.flag_reason
                UNION ALL SELECT phrase FROM core.recognition_word
                ORDER BY 1
                """, String.class);
    }

    private static <T> Map<String, T> storedByCode(String sql, Function<String, T> reading) {
        return asOwner()
                .query(sql, (row, number) -> Map.entry(row.getString("code"), reading.apply(row.getString("value"))))
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private static Map<String, Object> asMap(String json) {
        return JSON.readValue(json, new TypeReference<>() {});
    }
}
