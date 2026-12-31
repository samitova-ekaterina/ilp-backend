package io.github.samitovaekaterina.ilp.reference.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.reference.model.Scale;
import io.github.samitovaekaterina.ilp.reference.repository.ScaleRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** What the service of scales reads from a real database, and in how many queries. */
class ScaleServiceIT extends IntegrationTestBase {

    // Words no list of the catalogue has, one with a capital letter: the service gives a word as it is written.
    private static final String NAMES_GRAMMAR = "Zz names grammar";
    private static final String NAMES_SPEECH = "zz names speech";
    private static final String A_CONSTRUCTION = "zz construction";
    private static final String ANOTHER_CONSTRUCTION = "zz another construction";
    private static final String OF_PARSING = "zz start of an exercise";

    @Autowired
    private ScaleService service;

    @Autowired
    private ScaleRepository scales;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Long english;

    private Long russian;

    private Long oneType;

    private Long anotherType;

    // The scales of types the test itself has added: only they are removed after it.
    private final List<Object[]> added = new ArrayList<>();

    @BeforeEach
    void addWordsAndScalesOfTypesTheCatalogueDoesNotHave() {
        english = idOf("language", "en");
        russian = idOf("language", "ru");
        oneType = idOf("exercise_type", "gap_bank");
        anotherType = idOf("exercise_type", "free_text");
        addWord(english, "scale_named", NAMES_GRAMMAR, "grammar");
        addWord(english, "scale_named", NAMES_SPEECH, "speech");
        addWord(english, "grammar_construction", A_CONSTRUCTION, null);
        addWord(english, "exercise_start", OF_PARSING, null);
        addWord(russian, "grammar_construction", ANOTHER_CONSTRUCTION, null);
    }

    @AfterEach
    void removeWhatWasAdded() {
        asOwner().update("DELETE FROM core.recognition_word WHERE lower(phrase) LIKE 'zz %'");
        asOwner()
                .batchUpdate("DELETE FROM core.exercise_type_scale WHERE exercise_type_id = ? AND scale_id = ?", added);
    }

    @Test
    void everyScaleIsReadWithItsRowNumberAndItsCode() {
        assertThat(service.findAll())
                .hasSize(4)
                .containsExactlyInAnyOrderElementsOf(asOwner()
                        .query(
                                "SELECT id, code FROM core.scale",
                                (row, number) -> new ScaleInfo(row.getLong("id"), row.getString("code"))));
    }

    @Test
    void theWordsOfALanguageAreReadWithTheScalesTheyNameAndApartFromItsOtherWords() {
        ScaleWords words = service.findScaleWords(english);

        assertThat(words.namingAScale())
                .containsEntry(NAMES_GRAMMAR, scale("grammar"))
                .containsEntry(NAMES_SPEECH, scale("speech"))
                .doesNotContainKeys(A_CONSTRUCTION, OF_PARSING);
        assertThat(words.namingAConstruction())
                .contains(A_CONSTRUCTION)
                .doesNotContain(ANOTHER_CONSTRUCTION, OF_PARSING, NAMES_GRAMMAR);
        assertThat(service.findScaleWords(russian).namingAConstruction()).contains(ANOTHER_CONSTRUCTION);
        assertThat(service.findScaleWords(russian).namingAScale()).doesNotContainKeys(NAMES_GRAMMAR, NAMES_SPEECH);
    }

    @Test
    void theScalesOfATypeAreReadByTheRowNumberOfTheType() {
        addScaleOfType(oneType, "speech");
        addScaleOfType(anotherType, "speech");
        addScaleOfType(anotherType, "grammar");

        Map<Long, Set<ScaleInfo>> ofTypes = service.findScalesByExerciseTypeId();

        // Whatever the catalogue gives the types besides: every pair of the table, under the number of its type.
        Map<Long, Set<ScaleInfo>> inTheTable = new HashMap<>();
        asOwner()
                .query(
                        "SELECT t.exercise_type_id, s.id, s.code FROM core.exercise_type_scale t"
                                + " JOIN core.scale s ON s.id = t.scale_id",
                        row -> {
                            inTheTable
                                    .computeIfAbsent(row.getLong(1), type -> new HashSet<>())
                                    .add(new ScaleInfo(row.getLong(2), row.getString(3)));
                        });
        assertThat(ofTypes).isEqualTo(inTheTable);
        assertThat(ofTypes.get(oneType)).contains(scale("speech"));
        assertThat(ofTypes.get(anotherType)).contains(scale("speech"), scale("grammar"));
    }

    @Test
    void theNumberOfQueriesDoesNotGrowWithTheWordsNorWithTheScalesOfTypes() {
        long wordsBefore = queriesOf(() -> service.findScaleWords(english));
        long typesBefore = queriesOf(service::findScalesByExerciseTypeId);
        for (int i = 0; i < 20; i++) {
            addWord(english, "scale_named", "zz one more name " + i, i % 2 == 0 ? "writing" : "vocabulary");
            addWord(english, "grammar_construction", "zz one more construction " + i, null);
        }
        addScaleOfType(oneType, "speech");
        addScaleOfType(anotherType, "speech");
        addScaleOfType(anotherType, "grammar");

        assertThat(queriesOf(() -> service.findScaleWords(english)))
                .isEqualTo(wordsBefore)
                .isEqualTo(1);
        assertThat(queriesOf(service::findScalesByExerciseTypeId))
                .isEqualTo(typesBefore)
                .isEqualTo(1);
        assertThat(service.findScaleWords(english).namingAScale()).hasSizeGreaterThanOrEqualTo(22);
    }

    @Test
    void aChangedScaleDoesNotReachTheDatabase() {
        List<String> before = codes();

        // The class has no way to change a row, so the test changes the field directly.
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            for (Scale scale : scales.findAll()) {
                ReflectionTestUtils.setField(scale, "code", "changed");
            }
            entityManager.flush();
        });

        assertThat(codes()).hasSize(4).isEqualTo(before).doesNotContain("changed");
    }

    private <T> long queriesOf(Supplier<T> reading) {
        Statistics statistics =
                entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean before = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            reading.get();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(before);
        }
    }

    private static ScaleInfo scale(String code) {
        return new ScaleInfo(idOf("scale", code), code);
    }

    private static void addWord(Long language, String purpose, String phrase, String scale) {
        asOwner()
                .update(
                        "INSERT INTO core.recognition_word (language_id, purpose, phrase, scale_id)"
                                + " VALUES (?, ?, ?, (SELECT id FROM core.scale WHERE code = ?))",
                        language,
                        purpose,
                        phrase,
                        scale);
    }

    // A pair the catalogue already has is left as it is and is not removed afterwards.
    private void addScaleOfType(Long type, String scale) {
        Long scaleId = idOf("scale", scale);
        int rows = asOwner()
                .update(
                        "INSERT INTO core.exercise_type_scale (exercise_type_id, scale_id) VALUES (?, ?)"
                                + " ON CONFLICT DO NOTHING",
                        type,
                        scaleId);
        if (rows == 1) {
            added.add(new Object[] {type, scaleId});
        }
    }

    private static List<String> codes() {
        return asOwner().queryForList("SELECT code FROM core.scale ORDER BY code", String.class);
    }

    private static Long idOf(String table, String code) {
        return asOwner().queryForObject("SELECT id FROM core." + table + " WHERE code = ?", Long.class, code);
    }
}
