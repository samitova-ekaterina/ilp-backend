package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.reference.TestScales;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import liquibase.Liquibase;
import liquibase.exception.LiquibaseException;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The scales of an exercise moved from a column to a table of links. One database is taken through that migration and
 * back, and the same steps of the rule "an approved exercise has a scale" are tried on the old check and on the new one.
 */
@Tag("integration")
class ExerciseScaleTablesIT {

    private static final String CHANGELOG = "classpath:db/changelog/db.changelog-master.yaml";
    private static final String MIGRATION_FILES = "classpath:db/changelog/migrations/*.sql";

    // The migration that moves the scales; the file names start with the number, so a later one has a greater name.
    private static final String THE_MIGRATION = "0063";
    private static final String THE_MIGRATION_OF_THE_DATA = "0064";

    private static final String ACCEPTED = "accepted";
    private static final String REFUSED_BY_THE_RULE = "refused 23514";
    private static final String AT_ONCE = " at once";
    private static final String AT_THE_END = " at the end of the transaction";

    // The two exercises the steps add, with numbers far from those the database gives; they are removed after every
    // step, so the numbers and the codes are free again for the next one.
    private static final String THE_FIRST = "900000001";
    private static final String THE_SECOND = "900000002";
    private static final String THE_CODE_OF_THE_FIRST = "SCAXESTEP2";
    private static final String THE_CODE_OF_THE_SECOND = "SCAXESTEP3";
    // By their codes: a step may give an exercise another number.
    private static final String BOTH_REMOVED = "DELETE FROM core.exercise WHERE public_code IN ('"
            + THE_CODE_OF_THE_FIRST + "', '" + THE_CODE_OF_THE_SECOND + "')";
    private static final String A_DRAFT = added(THE_FIRST, "draft", THE_CODE_OF_THE_FIRST);
    private static final String ANOTHER_DRAFT = added(THE_SECOND, "draft", THE_CODE_OF_THE_SECOND);
    private static final String AN_APPROVED_ONE = added(THE_SECOND, "approved", THE_CODE_OF_THE_SECOND);

    // The database gives the exercise the next number of its own; no other number may be written by hand.
    private static final String THE_FIRST_GETS_ANOTHER_NUMBER =
            "UPDATE core.exercise SET id = DEFAULT WHERE public_code = '" + THE_CODE_OF_THE_FIRST + "'";

    // What the rule decided before this branch, whatever the moment of the refusal.
    private static final Map<String, String> THE_RULE = rule(
            "a draft has no scale", ACCEPTED,
            "a draft gets a scale and is approved", ACCEPTED,
            "a draft is approved without a scale", REFUSED_BY_THE_RULE,
            "an approved exercise is added without a scale", REFUSED_BY_THE_RULE,
            "the only scale of an approved exercise is taken away", REFUSED_BY_THE_RULE,
            "the scale of a draft is taken away", ACCEPTED,
            "an approved exercise becomes a draft again and loses its scale", ACCEPTED);

    private static final String APPROVED_BEFORE_ITS_SCALE = "a draft is approved and gets its scale afterwards";

    private static final String THE_REFUSAL = "An approved exercise must have a scale: exercise ";

    // A scale from the middle becomes the first of the chart: not the one with the smallest row number, nor the one
    // with the greatest.
    private static final String THE_CHART_CHANGED =
            "UPDATE core.scale SET display_order = display_order + 100 WHERE code <> 'writing'";
    private static final String THE_CHART_PUT_BACK =
            "UPDATE core.scale SET display_order = display_order - 100 WHERE code <> 'writing'";
    private static final String THE_CHART = "SELECT code FROM core.scale ORDER BY display_order";

    // The accepted table of the scales a type gives by itself, before the instruction of an exercise is read: a lost
    // or a changed pair is seen by name.
    private static final List<String> SCALES_OF_TYPES = TestScales.SCALES_OF_TYPES.entrySet().stream()
            .flatMap(type -> type.getValue().stream().map(scale -> type.getKey() + ": " + scale))
            .toList();

    // The six English words that name a scale, each with its scale.
    private static final List<String> WORDS_THAT_NAME_A_SCALE =
            TestScales.ENGLISH_WORDS_THAT_NAME_A_SCALE.entrySet().stream()
                    .map(word -> "scale_named: " + word.getKey() + " -> " + word.getValue())
                    .toList();

    // The 55 English words that name a grammatical construction; they add grammar and have no scale of their own.
    private static final List<String> WORDS_OF_CONSTRUCTIONS = TestScales.ENGLISH_WORDS_OF_CONSTRUCTIONS.stream()
            .map(word -> "grammar_construction: " + word)
            .toList();

    // A word of a construction in another language, added before the data is rolled back.
    private static final String A_RUSSIAN_WORD = "INSERT INTO core.recognition_word (language_id, purpose, phrase)"
            + " SELECT id, 'grammar_construction', 'zz падеж' FROM core.language WHERE code = 'ru'";

    private static final String WORDS =
            "SELECT w.purpose || ': ' || w.phrase || coalesce(' -> ' || s.code, '') FROM core.recognition_word w"
                    + " JOIN core.language l ON l.id = w.language_id LEFT JOIN core.scale s ON s.id = w.scale_id"
                    + " WHERE l.code = ? ORDER BY 1";

    /** Where the scales of an exercise are kept: the steps of the rule differ only in these statements. */
    private enum Scales {
        IN_THE_COLUMN(
                "UPDATE core.exercise SET scale_id = (SELECT id FROM core.scale WHERE code = '%2$s') WHERE id = %1$s",
                "UPDATE core.exercise SET scale_id = NULL WHERE id = %s",
                "SELECT e.id || ' ' || e.status || ' ' || s.code FROM core.exercise e"
                        + " JOIN core.scale s ON s.id = e.scale_id ORDER BY 1"),
        IN_THE_LINK(
                "INSERT INTO core.exercise_scale (exercise_id, scale_id)"
                        + " VALUES (%1$s, (SELECT id FROM core.scale WHERE code = '%2$s'))",
                "DELETE FROM core.exercise_scale WHERE exercise_id = %s",
                "SELECT e.id || ' ' || e.status || ' ' || s.code FROM core.exercise_scale x"
                        + " JOIN core.exercise e ON e.id = x.exercise_id JOIN core.scale s ON s.id = x.scale_id ORDER BY 1");

        private final String giving;
        private final String takingAll;
        private final String kept;

        Scales(String giving, String takingAll, String kept) {
            this.giving = giving;
            this.takingAll = takingAll;
            this.kept = kept;
        }

        String give(String exercise, String scale) {
            return giving.formatted(exercise, scale);
        }

        String takeAllFrom(String exercise) {
            return takingAll.formatted(exercise);
        }
    }

    /** What the database said to a step: accepted or refused, with the state of the refusal, its moment and its text. */
    private record Said(String verdict, String moment, String text) {

        static Said accepted() {
            return new Said(ACCEPTED, "", "");
        }

        static Said refused(SQLException refusal, String moment) {
            return new Said("refused " + refusal.getSQLState(), moment, describe(refusal));
        }

        // The driver is not among the libraries the tests are compiled with, so what the database added to its
        // refusal is read by the names of the driver's methods; a refusal of another kind keeps its own text.
        private static String describe(SQLException refusal) {
            try {
                Object said =
                        refusal.getClass().getMethod("getServerErrorMessage").invoke(refusal);
                return read(said, "getMessage") + " | " + read(said, "getSchema") + "." + read(said, "getTable") + " "
                        + read(said, "getConstraint");
            } catch (ReflectiveOperationException | RuntimeException notFromTheServer) {
                return refusal.getMessage();
            }
        }

        private static Object read(Object said, String method) throws ReflectiveOperationException {
            return said.getClass().getMethod(method).invoke(said);
        }
    }

    private static JdbcTemplate owner;

    private static List<String> inTheColumnBefore;
    private static List<String> inTheLinkAfter;
    private static List<String> inTheColumnAfterTheRollback;
    private static String withEveryScale;
    private static String firstInTheChart;
    private static List<String> theChartBefore;
    private static List<String> wordsBefore;
    private static List<String> wordsAfterTheRollback;
    private static List<String> russianAfterTheRollbackOfTheData;
    private static Integer pairsAfterTheRollbackOfTheData;
    private static Map<String, Said> saidBefore;
    private static Map<String, Said> saidAfter;
    private static Map<String, Said> saidAfterTheRollback;
    private static List<String> columnsBefore;
    private static List<String> columnsAfter;
    private static List<String> constraintsBefore;
    private static List<String> constraintsAfter;

    @BeforeAll
    static void takeADatabaseWithTheTestDataThroughTheMigrationAndBack() throws IOException, LiquibaseException {
        // Its own database: the one the other tests share has no test data, and the migration moves the scales of the
        // exercises that existed before it.
        DataSource database = TestDatabase.start().ownerDataSource();
        owner = new JdbcTemplate(database);
        int earlier = changeSetsBeforeTheBranch();
        // A rollback takes the last change sets of all, so the data goes back with whatever is written after it.
        int ofTheStructure = changeSetsOfTheFiles(name -> name.startsWith(THE_MIGRATION));
        int fromTheData = changeSetsOfTheFiles(name -> name.compareTo(THE_MIGRATION_OF_THE_DATA) >= 0);
        assertThat(ofTheStructure).isPositive();
        assertThat(fromTheData).isPositive();

        run(database, liquibase -> liquibase.update(earlier, ""));
        inTheColumnBefore = owner.queryForList(Scales.IN_THE_COLUMN.kept, String.class);
        wordsBefore = owner.queryForList(WORDS, String.class, "en");
        saidBefore = tryTheRule(Scales.IN_THE_COLUMN);
        columnsBefore = columnsOfTheExercise();
        constraintsBefore = constraintsOfTheExercise();

        run(database, liquibase -> liquibase.update(""));
        inTheLinkAfter = owner.queryForList(Scales.IN_THE_LINK.kept, String.class);
        saidAfter = tryTheRule(Scales.IN_THE_LINK);
        columnsAfter = columnsOfTheExercise();
        constraintsAfter = constraintsOfTheExercise();

        // The data goes back first and alone: together with the structure, the table of the pairs would be dropped
        // whatever the rollback of its rows does. A word of another language must stay.
        owner.update(A_RUSSIAN_WORD);
        run(database, liquibase -> liquibase.rollback(fromTheData, ""));
        pairsAfterTheRollbackOfTheData = rowsWhere("core.exercise_type_scale x", "true");
        wordsAfterTheRollback = owner.queryForList(WORDS, String.class, "en");
        russianAfterTheRollbackOfTheData = owner.queryForList(WORDS, String.class, "ru");
        owner.update("DELETE FROM core.recognition_word WHERE phrase = 'zz падеж'");

        giveOneExerciseEveryScaleAndChangeTheChart();
        run(database, liquibase -> liquibase.rollback(ofTheStructure, ""));
        inTheColumnAfterTheRollback = owner.queryForList(Scales.IN_THE_COLUMN.kept, String.class);
        saidAfterTheRollback = tryTheRule(Scales.IN_THE_COLUMN);
        owner.update(THE_CHART_PUT_BACK);

        // The tests below read the database as the branch leaves it.
        run(database, liquibase -> liquibase.update(""));
    }

    @Test
    void theScalesOfTheExercisesThatExistedAreKeptThroughTheMigrationAndBack() {
        // Seven approved exercises and two drafts of the test data had a scale: not one of them, and not only the
        // approved ones.
        assertThat(inTheColumnBefore).hasSize(9);
        assertThat(inTheColumnBefore.stream().filter(line -> line.contains(" approved ")))
                .hasSize(7);
        assertThat(inTheLinkAfter).isEqualTo(inTheColumnBefore);
        // The column holds one scale. The exercise that had every scale before the rollback keeps the one that stood
        // first in the chart then: not the one it had, nor the one with the smallest or the greatest row number.
        List<String> withOneChosen = new ArrayList<>(inTheColumnBefore);
        String chosen = withEveryScale.substring(0, withEveryScale.lastIndexOf(' ') + 1) + firstInTheChart;
        withOneChosen.set(withOneChosen.indexOf(withEveryScale), chosen);
        assertThat(chosen).isNotEqualTo(withEveryScale).endsWith(" writing");
        assertThat(owner.queryForList(THE_CHART, String.class)).isEqualTo(theChartBefore);
        assertThat(inTheColumnAfterTheRollback).isEqualTo(withOneChosen);
        assertThat(owner.queryForList(Scales.IN_THE_LINK.kept, String.class)).isEqualTo(withOneChosen);
    }

    @Test
    void everyApprovedExerciseOfTheTestDataHasAScale() {
        assertThat(rowsWhere("core.exercise e", "e.status = 'approved'")).isEqualTo(7);
        assertThat(rowsWhere(
                        "core.exercise e",
                        "e.status = 'approved'"
                                + " AND NOT EXISTS (SELECT 1 FROM core.exercise_scale x WHERE x.exercise_id = e.id)"))
                .isZero();
    }

    @Test
    void theRuleAcceptsAndRefusesWhatItDidBeforeTheMigration() {
        assertThat(verdictsOf(saidBefore)).containsAllEntriesOf(THE_RULE);
        assertThat(verdictsOf(saidAfter)).containsAllEntriesOf(THE_RULE);
        assertThat(saidAfterTheRollback).isEqualTo(saidBefore);
    }

    @Test
    void theOldCheckRefusedAtOnceAndTheNewRuleRefusesAtTheEndSoTheOrderInsideATransactionIsFree() {
        assertThat(momentsOfTheRefusalsIn(saidBefore)).containsOnly(AT_ONCE);
        assertThat(momentsOfTheRefusalsIn(saidAfter)).containsOnly(AT_THE_END);
        // The one step the two ways decide differently: the column had to be filled before the status changed.
        assertThat(saidBefore.get(APPROVED_BEFORE_ITS_SCALE).verdict()).isEqualTo(REFUSED_BY_THE_RULE);
        assertThat(saidAfter.get(APPROVED_BEFORE_ITS_SCALE).verdict()).isEqualTo(ACCEPTED);
    }

    @Test
    void onlyTheColumnOfTheScaleAndItsTwoConstraintsLeftTheTableOfExercisesAndOnlyTheTriggerCame() {
        List<String> columnsLeft = new ArrayList<>(columnsBefore);
        columnsLeft.remove("scale_id");
        List<String> constraintsLeft = new ArrayList<>(constraintsBefore);
        constraintsLeft.removeIf(constraint -> constraint.startsWith("ck_exercise__approved_has_scale ")
                || constraint.startsWith("fk_exercise__scale "));

        assertThat(columnsBefore).contains("scale_id").hasSize(columnsLeft.size() + 1);
        assertThat(columnsAfter).isEqualTo(columnsLeft);
        assertThat(constraintsBefore).hasSize(constraintsLeft.size() + 2);
        // The database lists a trigger that is put off among the constraints of its table.
        assertThat(constraintsAfter)
                .containsExactlyInAnyOrderElementsOf(with(
                        constraintsLeft, "trg_exercise__approved_has_scale TRIGGER DEFERRABLE INITIALLY DEFERRED"));
    }

    @Test
    void anExerciseHasAScaleOnceAndBothOfThemExist() {
        Scales scales = Scales.IN_THE_LINK;
        List<String> withAScale = List.of(A_DRAFT, scales.give(THE_FIRST, "grammar"));

        assertThat(said(withAScale, List.of(scales.give(THE_FIRST, "grammar"))).text())
                .contains("pk_exercise_scale");
        assertThat(said(withAScale, List.of(scales.give(THE_FIRST, "writing"))).verdict())
                .isEqualTo(ACCEPTED);
        assertThat(said(List.of(A_DRAFT), List.of(scales.give(THE_FIRST, "no such scale")))
                        .verdict())
                .isEqualTo("refused 23502");
        assertThat(said(
                                List.of(A_DRAFT),
                                List.of("INSERT INTO core.exercise_scale (exercise_id, scale_id) VALUES (" + THE_FIRST
                                        + ", (SELECT max(id) + 1 FROM core.scale))"))
                        .text())
                .contains("fk_exercise_scale__scale");
        assertThat(said(
                                List.of(),
                                List.of("INSERT INTO core.exercise_scale (exercise_id, scale_id)"
                                        + " SELECT (SELECT max(id) + 1 FROM core.exercise), min(id) FROM core.scale"))
                        .text())
                .contains("fk_exercise_scale__exercise");
    }

    @Test
    void oneOfTwoScalesMayBeTakenAwayFromAnApprovedExerciseAndItsLastLinkMayNotBeMovedToAnotherOne() {
        Scales scales = Scales.IN_THE_LINK;
        String approved = "UPDATE core.exercise SET status = 'approved' WHERE id = " + THE_FIRST;
        List<String> approvedWithTwo =
                List.of(A_DRAFT, scales.give(THE_FIRST, "grammar"), scales.give(THE_FIRST, "writing"), approved);
        List<String> approvedWithOne = List.of(A_DRAFT, ANOTHER_DRAFT, scales.give(THE_FIRST, "grammar"), approved);
        String oneScaleAway = "DELETE FROM core.exercise_scale WHERE exercise_id = " + THE_FIRST
                + " AND scale_id = (SELECT id FROM core.scale WHERE code = 'writing')";
        String moved =
                "UPDATE core.exercise_scale SET exercise_id = " + THE_SECOND + " WHERE exercise_id = " + THE_FIRST;

        assertThat(said(approvedWithTwo, List.of(oneScaleAway)).verdict()).isEqualTo(ACCEPTED);
        assertThat(said(approvedWithTwo, List.of(scales.takeAllFrom(THE_FIRST))).verdict())
                .isEqualTo(REFUSED_BY_THE_RULE);
        assertThat(said(approvedWithOne, List.of(moved)))
                .isEqualTo(new Said(
                        REFUSED_BY_THE_RULE,
                        AT_THE_END,
                        THE_REFUSAL + THE_FIRST + " | core.exercise_scale trg_exercise_scale__approved_has_scale"));
    }

    @Test
    void theOnlyScaleOfAnApprovedExerciseIsReplacedByAnotherInOneTransaction() {
        Scales scales = Scales.IN_THE_LINK;
        List<String> approvedWithOne = List.of(
                A_DRAFT,
                scales.give(THE_FIRST, "grammar"),
                "UPDATE core.exercise SET status = 'approved' WHERE id = " + THE_FIRST);

        // Between the two statements the exercise has no scale: the rule waits for the end of the transaction.
        assertThat(said(approvedWithOne, List.of(scales.takeAllFrom(THE_FIRST), scales.give(THE_FIRST, "writing")))
                        .verdict())
                .isEqualTo(ACCEPTED);
    }

    @Test
    void anApprovedExerciseIsRemovedTogetherWithItsScales() {
        Scales scales = Scales.IN_THE_LINK;
        List<String> approved = List.of(
                A_DRAFT,
                scales.give(THE_FIRST, "grammar"),
                "UPDATE core.exercise SET status = 'approved' WHERE id = " + THE_FIRST);

        // The links go with the exercise, and the rule finds no exercise left to judge.
        assertThat(said(approved, List.of("DELETE FROM core.exercise WHERE id = " + THE_FIRST))
                        .verdict())
                .isEqualTo(ACCEPTED);
    }

    @Test
    void anApprovedExerciseWithoutAScaleIsRefusedWhenItGetsAnotherNumberInTheSameTransaction() {
        Scales scales = Scales.IN_THE_LINK;
        String approved = "UPDATE core.exercise SET status = 'approved' WHERE id = " + THE_FIRST;
        String addedAsApproved = added(THE_FIRST, "approved", THE_CODE_OF_THE_FIRST);
        List<String> approvedWithOne = List.of(A_DRAFT, ANOTHER_DRAFT, scales.give(THE_FIRST, "grammar"), approved);
        String moved =
                "UPDATE core.exercise_scale SET exercise_id = " + THE_SECOND + " WHERE exercise_id = " + THE_FIRST;

        // The check remembers the number the exercise had and would find no exercise to judge under it.
        List<List<String>> leftWithoutAScale = List.of(
                List.of(approved, THE_FIRST_GETS_ANOTHER_NUMBER),
                List.of(scales.takeAllFrom(THE_FIRST), THE_FIRST_GETS_ANOTHER_NUMBER),
                List.of(moved, THE_FIRST_GETS_ANOTHER_NUMBER));
        assertThat(saidOfTheNewNumber(List.of(A_DRAFT), leftWithoutAScale.get(0)))
                .isEqualTo(REFUSED_BY_THE_RULE + AT_THE_END);
        assertThat(saidOfTheNewNumber(List.of(), List.of(addedAsApproved, THE_FIRST_GETS_ANOTHER_NUMBER)))
                .isEqualTo(REFUSED_BY_THE_RULE + AT_THE_END);
        assertThat(saidOfTheNewNumber(approvedWithOne, leftWithoutAScale.get(1)))
                .isEqualTo(REFUSED_BY_THE_RULE + AT_THE_END);
        assertThat(saidOfTheNewNumber(approvedWithOne, leftWithoutAScale.get(2)))
                .isEqualTo(REFUSED_BY_THE_RULE + AT_THE_END);
    }

    @Test
    void anotherNumberIsAcceptedForADraftAndForAnApprovedExerciseThatGetsAScaleUnderIt() {
        Scales scales = Scales.IN_THE_LINK;
        String approved = "UPDATE core.exercise SET status = 'approved' WHERE id = " + THE_FIRST;
        List<String> approvedWithOne = List.of(A_DRAFT, scales.give(THE_FIRST, "grammar"), approved);
        String aScaleUnderTheNewNumber = "INSERT INTO core.exercise_scale (exercise_id, scale_id)"
                + " SELECT e.id, s.id FROM core.exercise e, core.scale s"
                + " WHERE e.public_code = '" + THE_CODE_OF_THE_FIRST + "' AND s.code = 'writing'";

        assertThat(said(List.of(A_DRAFT), List.of(THE_FIRST_GETS_ANOTHER_NUMBER))
                        .verdict())
                .isEqualTo(ACCEPTED);
        assertThat(said(
                                approvedWithOne,
                                List.of(
                                        scales.takeAllFrom(THE_FIRST),
                                        THE_FIRST_GETS_ANOTHER_NUMBER,
                                        aScaleUnderTheNewNumber))
                        .verdict())
                .isEqualTo(ACCEPTED);
        // With its scales an exercise keeps its number: the links hold the old one.
        assertThat(said(approvedWithOne, List.of(THE_FIRST_GETS_ANOTHER_NUMBER)).text())
                .contains("fk_exercise_scale__exercise");
    }

    @Test
    void theNumberChangedBeforeTheApprovalOrTogetherWithItIsJudgedUnderTheNewNumber() {
        String approved =
                "UPDATE core.exercise SET status = 'approved' WHERE public_code = '" + THE_CODE_OF_THE_FIRST + "'";
        String approvedUnderAnotherNumber = "UPDATE core.exercise SET status = 'approved', id = DEFAULT"
                + " WHERE public_code = '" + THE_CODE_OF_THE_FIRST + "'";

        assertThat(saidOfTheNewNumber(List.of(A_DRAFT), List.of(THE_FIRST_GETS_ANOTHER_NUMBER, approved)))
                .isEqualTo(REFUSED_BY_THE_RULE + AT_THE_END);
        assertThat(saidOfTheNewNumber(List.of(A_DRAFT), List.of(approvedUnderAnotherNumber)))
                .isEqualTo(REFUSED_BY_THE_RULE + AT_THE_END);
    }

    @Test
    void theRefusalNamesTheRuleItsTriggerAndTheNumberOfTheExerciseAndNothingOfItsText() {
        List<String> draft = List.of(A_DRAFT);
        String approved = "UPDATE core.exercise SET status = 'approved' WHERE id = " + THE_FIRST;

        assertThat(said(draft, List.of(approved)))
                .isEqualTo(new Said(
                        REFUSED_BY_THE_RULE,
                        AT_THE_END,
                        THE_REFUSAL + THE_FIRST + " | core.exercise trg_exercise__approved_has_scale"));
    }

    @Test
    void everyTypeOfTheCatalogueHasAScaleAndTheScalesAreThoseOfTheAcceptedTable() {
        assertThat(rowsWhere("core.exercise_type t", "true")).isEqualTo(34);
        assertThat(owner.queryForList(
                        "SELECT code FROM core.exercise_type t WHERE NOT EXISTS"
                                + " (SELECT 1 FROM core.exercise_type_scale x WHERE x.exercise_type_id = t.id)",
                        String.class))
                .isEmpty();
        assertThat(owner.queryForList(
                        "SELECT t.code || ': ' || s.code FROM core.exercise_type_scale x"
                                + " JOIN core.exercise_type t ON t.id = x.exercise_type_id"
                                + " JOIN core.scale s ON s.id = x.scale_id",
                        String.class))
                .containsExactlyInAnyOrderElementsOf(SCALES_OF_TYPES);
        // Rolled back alone, the migration of the data left no pair behind.
        assertThat(pairsAfterTheRollbackOfTheData).isZero();
    }

    @Test
    void englishHasTheWordsOfTheScalesBesidesItsWordsOfParsingAndRussianHasNone() {
        List<String> ofScales = new ArrayList<>(WORDS_THAT_NAME_A_SCALE);
        ofScales.addAll(WORDS_OF_CONSTRUCTIONS);
        List<String> now = owner.queryForList(WORDS, String.class, "en");

        assertThat(ofScales).hasSize(61).doesNotHaveDuplicates();
        assertThat(now.stream()
                        .filter(word -> word.startsWith("scale_named: ") || word.startsWith("grammar_construction: ")))
                .containsExactlyInAnyOrderElementsOf(ofScales);
        // The words of parsing are the same rows as before, and the rollback takes away only the words of the scales.
        assertThat(wordsBefore).hasSize(31);
        assertThat(now).hasSize(92).containsAll(wordsBefore);
        assertThat(wordsAfterTheRollback).isEqualTo(wordsBefore);
        assertThat(russianAfterTheRollbackOfTheData).containsExactly("grammar_construction: zz падеж");
        assertThat(owner.queryForList(WORDS, String.class, "ru")).isEmpty();
    }

    @Test
    void aTypeOfExercisesHasAScaleOnceAndBothOfThemExist() {
        String aPair = "INSERT INTO core.exercise_type_scale (exercise_type_id, scale_id)"
                + " SELECT min(t.id), min(s.id) FROM core.exercise_type t, core.scale s";
        // A pair the reference data does not have: no type with this number exists.
        String ofNoType = "INSERT INTO core.exercise_type_scale (exercise_type_id, scale_id)"
                + " SELECT (SELECT max(id) + 1 FROM core.exercise_type), min(id) FROM core.scale";
        String ofNoScale = "INSERT INTO core.exercise_type_scale (exercise_type_id, scale_id)"
                + " SELECT min(id), (SELECT max(id) + 1 FROM core.scale) FROM core.exercise_type";
        String emptied = "DELETE FROM core.exercise_type_scale";

        assertThat(undone(emptied, aPair)).isEmpty();
        assertThat(undone(emptied, aPair, aPair)).contains("pk_exercise_type_scale");
        assertThat(undone(emptied, ofNoType)).contains("fk_exercise_type_scale__exercise_type");
        assertThat(undone(emptied, ofNoScale)).contains("fk_exercise_type_scale__scale");
    }

    @Test
    void theApplicationWritesTheScalesOfExercisesAndOnlyReadsTheScalesOfTypes() {
        List<String> rowsOnly = List.of("SELECT", "INSERT", "UPDATE", "DELETE");
        for (String action : List.of("SELECT", "INSERT", "UPDATE", "DELETE", "TRUNCATE", "REFERENCES", "TRIGGER")) {
            boolean reading = action.equals("SELECT");
            assertThat(mayDo("ilp_write", "core.exercise_scale", action))
                    .as("ilp_write core.exercise_scale " + action)
                    .isEqualTo(rowsOnly.contains(action));
            assertThat(mayDo("ilp_read", "core.exercise_scale", action))
                    .as("ilp_read core.exercise_scale " + action)
                    .isEqualTo(reading);
            assertThat(mayDo("ilp_write", "core.exercise_type_scale", action))
                    .as("ilp_write core.exercise_type_scale " + action)
                    .isEqualTo(reading);
            assertThat(mayDo("ilp_read", "core.exercise_type_scale", action))
                    .as("ilp_read core.exercise_type_scale " + action)
                    .isEqualTo(reading);
        }
    }

    // Every step in the same order for both ways; the last one is the step they decide differently.
    private static Map<String, Said> tryTheRule(Scales scales) {
        String approved = "UPDATE core.exercise SET status = 'approved' WHERE id = " + THE_FIRST;
        String aDraftAgain = "UPDATE core.exercise SET status = 'draft' WHERE id = " + THE_FIRST;
        String itsScale = scales.give(THE_FIRST, "grammar");
        String noScale = scales.takeAllFrom(THE_FIRST);
        List<String> approvedWithAScale = List.of(A_DRAFT, itsScale, approved);
        List<String> names = new ArrayList<>(THE_RULE.keySet());

        Map<String, Said> said = new LinkedHashMap<>();
        said.put(names.get(0), said(List.of(), List.of(A_DRAFT)));
        said.put(names.get(1), said(List.of(A_DRAFT), List.of(itsScale, approved)));
        said.put(names.get(2), said(List.of(A_DRAFT), List.of(approved)));
        said.put(names.get(3), said(List.of(), List.of(AN_APPROVED_ONE)));
        said.put(names.get(4), said(approvedWithAScale, List.of(noScale)));
        said.put(names.get(5), said(List.of(A_DRAFT, itsScale), List.of(noScale)));
        said.put(names.get(6), said(approvedWithAScale, List.of(aDraftAgain, noScale)));
        said.put(APPROVED_BEFORE_ITS_SCALE, said(List.of(A_DRAFT), List.of(approved, itsScale)));
        return said;
    }

    // One step with real ends: the preparation is saved, the action is judged in its own transaction, at once or when
    // that transaction ends, and the exercises of the step are removed.
    private static Said said(List<String> preparation, List<String> action) {
        try (Connection connection = owner.getDataSource().getConnection();
                Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            try {
                for (String sql : preparation) {
                    statement.execute(sql);
                }
                connection.commit();
                Optional<SQLException> atOnce = refusalOf(statement, action);
                if (atOnce.isPresent()) {
                    return Said.refused(atOnce.get(), AT_ONCE);
                }
                try {
                    connection.commit();
                    return Said.accepted();
                } catch (SQLException atTheEnd) {
                    return Said.refused(atTheEnd, AT_THE_END);
                }
            } finally {
                connection.rollback();
                statement.execute(BOTH_REMOVED);
                connection.commit();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("The step could not be prepared", e);
        }
    }

    // The verdict and its moment for a step that renumbers the first exercise; a refusal must name the new number.
    private static String saidOfTheNewNumber(List<String> preparation, List<String> action) {
        Said said = said(preparation, action);
        if (!said.verdict().equals(ACCEPTED)) {
            // A refused transaction does not give the number back: the last one given is the new number.
            String given = owner.queryForObject("SELECT last_value::text FROM core.exercise_id_seq", String.class);
            assertThat(said.text())
                    .isEqualTo(THE_REFUSAL + given + " | core.exercise trg_exercise__approved_has_scale");
            assertThat(given).isNotIn(THE_FIRST, THE_SECOND);
        }
        return said.verdict() + said.moment();
    }

    // The text of the first refusal, or nothing; the statements are undone, so the scales of the types stay.
    private static String undone(String... statements) {
        try (Connection connection = owner.getDataSource().getConnection();
                Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            try {
                return refusalOf(statement, List.of(statements))
                        .map(SQLException::getMessage)
                        .orElse("");
            } finally {
                connection.rollback();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("The statements could not be tried", e);
        }
    }

    // Before the rollback one approved exercise gets every scale, so the rollback has to choose; and the chart is
    // changed, so its first scale cannot be told by the row numbers.
    private static void giveOneExerciseEveryScaleAndChangeTheChart() {
        theChartBefore = owner.queryForList(THE_CHART, String.class);
        owner.update(THE_CHART_CHANGED);
        firstInTheChart = owner.queryForList(THE_CHART, String.class).get(0);
        withEveryScale = inTheColumnBefore.stream()
                .filter(line -> line.contains(" approved ") && !line.endsWith(" " + firstInTheChart))
                .findFirst()
                .orElseThrow();
        owner.update(
                "INSERT INTO core.exercise_scale (exercise_id, scale_id) SELECT ?, id FROM core.scale"
                        + " ON CONFLICT DO NOTHING",
                Long.valueOf(withEveryScale.substring(0, withEveryScale.indexOf(' '))));
    }

    private static Optional<SQLException> refusalOf(Statement statement, List<String> statements) {
        for (String sql : statements) {
            try {
                statement.execute(sql);
            } catch (SQLException refusal) {
                return Optional.of(refusal);
            }
        }
        return Optional.empty();
    }

    private static Map<String, String> verdictsOf(Map<String, Said> said) {
        return said.entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey, step -> step.getValue().verdict()));
    }

    private static List<String> momentsOfTheRefusalsIn(Map<String, Said> said) {
        List<String> moments = said.values().stream()
                .filter(step -> !step.verdict().equals(ACCEPTED))
                .map(Said::moment)
                .toList();
        // Not an empty list that would agree with anything.
        assertThat(moments).hasSizeGreaterThanOrEqualTo(3);
        return moments;
    }

    private static String added(String id, String status, String publicCode) {
        return ("INSERT INTO core.exercise (id, parsing_run_id, status, instruction_text, source_page, public_code)"
                        + " OVERRIDING SYSTEM VALUE VALUES (%s, (SELECT min(id) FROM core.parsing_run), '%s',"
                        + " 'Complete the sentences.', 1, '%s')")
                .formatted(id, status, publicCode);
    }

    private static Map<String, String> rule(String... stepsAndVerdicts) {
        Map<String, String> rule = new LinkedHashMap<>();
        for (int i = 0; i < stepsAndVerdicts.length; i += 2) {
            rule.put(stepsAndVerdicts[i], stepsAndVerdicts[i + 1]);
        }
        return rule;
    }

    private static List<String> with(List<String> lines, String oneMore) {
        List<String> all = new ArrayList<>(lines);
        all.add(oneMore);
        return all;
    }

    private static List<String> columnsOfTheExercise() {
        return owner.queryForList(
                "SELECT column_name::text FROM information_schema.columns"
                        + " WHERE table_schema = 'core' AND table_name = 'exercise' ORDER BY 1",
                String.class);
    }

    private static List<String> constraintsOfTheExercise() {
        return owner.queryForList(
                "SELECT conname || ' ' || pg_get_constraintdef(oid) FROM pg_constraint"
                        + " WHERE conrelid = 'core.exercise'::regclass ORDER BY 1",
                String.class);
    }

    private static Integer rowsWhere(String table, String condition) {
        return owner.queryForObject("SELECT count(*) FROM " + table + " WHERE " + condition, Integer.class);
    }

    private static Boolean mayDo(String role, String table, String action) {
        return owner.queryForObject("SELECT has_table_privilege(?, ?, ?)", Boolean.class, role, table, action);
    }

    // The change sets written before the migration of the scales; the test data is counted too.
    private static int changeSetsBeforeTheBranch() throws IOException {
        return changeSetsOfTheFiles(name -> name.compareTo(THE_MIGRATION) < 0);
    }

    private static int changeSetsOfTheFiles(Predicate<String> named) throws IOException {
        int count = 0;
        for (Resource file : new PathMatchingResourcePatternResolver().getResources(MIGRATION_FILES)) {
            if (named.test(file.getFilename())) {
                count += changeSetsIn(file);
            }
        }
        return count;
    }

    private static int changeSetsIn(Resource file) throws IOException {
        return (int) file.getContentAsString(StandardCharsets.UTF_8)
                .lines()
                .filter(line -> line.startsWith("--changeset"))
                .count();
    }

    /** One command to Liquibase, prepared the way the application prepares it. */
    private interface Step {
        void run(Liquibase liquibase) throws LiquibaseException;
    }

    private static void run(DataSource database, Step step) throws LiquibaseException {
        SpringLiquibase liquibase = new SpringLiquibase() {
            @Override
            protected void performUpdate(Liquibase prepared) throws LiquibaseException {
                step.run(prepared);
            }
        };
        liquibase.setDataSource(database);
        liquibase.setChangeLog(CHANGELOG);
        liquibase.setResourceLoader(new DefaultResourceLoader());
        liquibase.afterPropertiesSet();
    }
}
