package io.github.samitovaekaterina.ilp.practice.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.materials.LibraryData;
import io.github.samitovaekaterina.ilp.materials.service.StudyTask;
import io.github.samitovaekaterina.ilp.materials.service.StudyTasks;
import io.github.samitovaekaterina.ilp.reference.AddedLanguages;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

class NextTaskIT extends IntegrationTestBase {

    private static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    private static final String GAP =
            "{\"parts\": [{\"id\": \"g1\", \"key\": [\"goes\"], \"position\": 4, \"isExample\": false}]}";

    private static final String EXAMPLE = GAP.replace("false", "true");

    private static final int MORE_THAN_ONE_PORTION = 201;

    @Autowired
    private MockMvc mockMvc;

    // Inside an operation it works on the same connection, so it sees the cursors of the operation.
    @Autowired
    private JdbcTemplate application;

    @Autowired
    private NextTask next;

    @Autowired
    private StudyTasks studyTasks;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private final LibraryData data = new LibraryData(asOwner());

    private final AddedLanguages languages = new AddedLanguages(asOwner());

    private TestUsers users;

    private Long ben;

    private long material;

    private long run;

    private long link;

    @BeforeEach
    void aLearnerWithAParsedMaterialInTheOwnCourse() throws Exception {
        users = new TestUsers(mockMvc, "next-task.test");
        users.learner("ben");
        ben = users.idOf("ben");
        material = data.material(ben, "English File", "A2", "parsed", UPLOADED);
        data.placeInAnOwnCourse(material);
        link = data.selfDirectedLink(material);
        run = data.run(material, UPLOADED, "completed");
    }

    @AfterEach
    void removeTheUsers() {
        users.removeAll();
        languages.removeAll();
    }

    // Materials and exercises are written against the order, so that the numbers of the rows cannot give it by chance.
    @Test
    void theTasksGoByMaterialThenAsInTheDocument() {
        long laterMaterial = materialInTheSameCourse(UPLOADED.plusSeconds(60));
        long fifth = task(exercise(data.run(laterMaterial, UPLOADED.plusSeconds(60), "completed"), 1), 1, 1);
        long onPageTwo = exercise(run, 2);
        long fourth = task(onPageTwo, 2, 1);
        long lowerOnPageOne = exercise(run, 1);
        long second = task(lowerOnPageOne, 1, 5);
        long third = task(lowerOnPageOne, 1, 6);
        long first = task(exercise(run, 1), 1, 2);

        assertThat(answeredOneByOne()).containsExactly(first, second, third, fourth, fifth);
    }

    @Test
    void aMaterialUploadedEarlierGoesFirstThoughItWasPlacedLater() {
        long inTheLater = task(exercise(run, 1), 1, 1);
        long earlier = materialInTheSameCourse(UPLOADED.minusSeconds(60));
        long inTheEarlier = task(exercise(data.run(earlier, UPLOADED, "completed"), 9), 9, 1);

        assertThat(answeredOneByOne()).containsExactly(inTheEarlier, inTheLater);
    }

    // Without an order of the materials themselves the pages of the two would mix.
    @Test
    void materialsUploadedAtOneMomentGoOneAfterTheOther() {
        long other = materialInTheSameCourse(UPLOADED);
        long inTheOther = task(exercise(data.run(other, UPLOADED, "completed"), 1), 1, 1);
        long onPageTwo = task(exercise(run, 2), 2, 1);
        long onPageOne = task(exercise(run, 1), 1, 1);

        assertThat(answeredOneByOne()).containsExactly(onPageOne, onPageTwo, inTheOther);
    }

    @Test
    void theTasksOfAnExerciseGoByTheirNumbers() {
        long exercise = exercise(run, 1);
        long written = task(exercise, 1, 1);
        long writtenLater = task(exercise, 1, 2);
        // A change writes the row anew, so the second one is changed too: the database then keeps them in this order.
        asOwner().update("UPDATE core.task SET number_in_exercise = 3 WHERE id = ?", written);
        asOwner().update("UPDATE core.task SET number_in_exercise = 1 WHERE id = ?", writtenLater);

        assertThat(answeredOneByOne()).containsExactly(writtenLater, written);
    }

    @Test
    void theTasksOfTwoOwnCoursesAreGivenEachInItsOwnLink() {
        long otherMaterial = data.material(ben, "Another language", "A2", "parsed", UPLOADED.plusSeconds(60));
        languages.openForMaterials("ru");
        data.inLanguage(otherMaterial, "ru");
        data.placeInAnOwnCourse(otherMaterial);
        long otherLink = data.selfDirectedLink(otherMaterial);
        long exercise = exercise(data.run(otherMaterial, UPLOADED, "completed"), 1);
        Chosen first = new Chosen(link, task(exercise(run, 1), 1, 1));
        Chosen second = new Chosen(otherLink, task(exercise, 1, 1));
        Chosen third = new Chosen(otherLink, task(exercise, 1, 2));
        assertThat(chosen()).contains(first);

        data.answer(first.taskId(), link, "correct");
        assertThat(chosen()).contains(second);
        assertThat(stillOpen(second)).isPresent();
        assertThat(stillOpen(new Chosen(link, second.taskId()))).isEmpty();

        data.answer(second.taskId(), otherLink, "correct");
        assertThat(chosen()).contains(third);
    }

    /** What hides the first exercise of the material from the learner who studies it. */
    enum Hidden {
        EXCLUDED(it -> it.data.exclude(it.hiddenExercise)),
        ARCHIVED(it -> it.data.archiveExercise(it.hiddenExercise)),
        OF_ANOTHER_TYPE(it -> it.data.giveType(it.hiddenExercise, "ordering")),
        IN_AN_ARCHIVED_MATERIAL(it -> it.data.archive(it.hiddenMaterial)),
        IN_A_MATERIAL_PARSED_ANEW(it -> it.asOwner()
                .update("UPDATE core.material SET processing_status = 'processing' WHERE id = ?", it.hiddenMaterial)),
        OF_AN_EARLIER_RUN(it -> it.data.run(it.hiddenMaterial, UPLOADED.plusSeconds(600), "completed"));

        private final Consumer<NextTaskIT> hide;

        Hidden(Consumer<NextTaskIT> hide) {
            this.hide = hide;
        }
    }

    /** The numbers of a choice, without what the task says. */
    private record Chosen(Long linkId, Long taskId) {}

    private long hiddenMaterial;

    private long hiddenExercise;

    @ParameterizedTest
    @EnumSource(Hidden.class)
    void whatALearnerMayNotSeeIsNeitherChosenNorStillOpen(Hidden hidden) {
        hiddenMaterial = material;
        hiddenExercise = exercise(run, 1);
        Chosen first = new Chosen(link, task(hiddenExercise, 1, 1));
        long other = materialInTheSameCourse(UPLOADED.plusSeconds(60));
        long seen = task(exercise(data.run(other, UPLOADED.plusSeconds(60), "completed"), 1), 1, 1);
        assertThat(chosen()).contains(first);
        assertThat(stillOpen(first)).isPresent();

        hidden.hide.accept(this);

        assertThat(chosen()).contains(new Chosen(link, seen));
        assertThat(stillOpen(first)).isEmpty();
    }

    // All in one material: a hidden exercise hides neither the others nor the material.
    @Test
    void ofThreeExercisesOnlyTheApprovedOneIsGiven() {
        long draft = data.typedExercise(run, "draft");
        data.head(draft, 1, null, null, "");
        Chosen inTheDraft = new Chosen(link, task(draft, 1, 1));
        long excluded = exercise(run, 2);
        Chosen inTheExcluded = new Chosen(link, task(excluded, 2, 1));
        data.exclude(excluded);
        Chosen approved = new Chosen(link, task(exercise(run, 3), 3, 1));

        assertThat(chosen()).contains(approved);
        assertThat(stillOpen(approved)).isPresent();
        assertThat(stillOpen(inTheDraft)).isEmpty();
        assertThat(stillOpen(inTheExcluded)).isEmpty();

        assertThat(answeredOneByOne()).containsExactly(approved.taskId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"correct", "incorrect", "awaiting_review"})
    void aTaskWithAnyAnswerIsNotNewAnyMore(String result) {
        long exercise = exercise(run, 1);
        long first = task(exercise, 1, 1);
        long second = task(exercise, 1, 2);

        data.answer(first, link, result);
        assertThat(chosen()).contains(new Chosen(link, second));

        data.answer(second, link, result);
        assertThat(chosen()).isEmpty();
    }

    // At the first task the author gives it a gap and then makes an example of the second one. At every moment a task
    // has a gap, so the learner must get one.
    @Test
    void aChangeDuringTheChoiceIsSeenAsAWholeOrNotAtAll() {
        long exercise = exercise(run, 1);
        long first = data.task(exercise, "She ___ home.", EXAMPLE, 1, 1);
        long second = task(exercise, 1, 2);
        List<Long> seen = new ArrayList<>();

        Optional<StudyTask> given = studyTasks.first(List.of(courseOfTheLink()), TaskViews.SHOWN_TYPES, task -> {
            if (seen.isEmpty()) {
                write(GAP, first);
                write(EXAMPLE, second);
            }
            seen.add(task.taskId());
            return TaskViews.hasPartsToCheck(task.body());
        });

        assertThat(seen).containsExactly(first, second);
        assertThat(given).get().extracting(StudyTask::taskId).isEqualTo(second);
        assertThat(chosen()).contains(new Chosen(link, first));
    }

    @Test
    void aDraftIsNotSeen() {
        long draft = data.typedExercise(run, "draft");
        Chosen inTheDraft = new Chosen(link, data.task(draft, "She ___ home.", GAP, 1, 1));

        assertThat(chosen()).isEmpty();
        assertThat(stillOpen(inTheDraft)).isEmpty();
    }

    @Test
    void aTaskThatIsAnExampleAsAWholeIsPassedBy() {
        long exercise = exercise(run, 1);
        long example = data.task(exercise, "She ___ home.", EXAMPLE, 1, 1);
        long gap = task(exercise, 1, 2);

        assertThat(chosen()).contains(new Chosen(link, gap));
        assertThat(stillOpen(new Chosen(link, example))).isEmpty();
    }

    @Test
    void aFailedRunAfterTheShownOneHidesNothing() {
        long task = task(exercise(run, 1), 1, 1);
        data.run(material, UPLOADED.plusSeconds(600), "failed");

        assertThat(chosen()).contains(new Chosen(link, task));
    }

    @Test
    void aLearnerStudiesTheOwnCourseOnly() throws Exception {
        task(exercise(run, 1), 1, 1);
        long outside = data.material(ben, "For the learners", "A2", "parsed", UPLOADED.minusSeconds(60));
        task(exercise(data.run(outside, UPLOADED, "completed"), 1), 1, 1);
        users.learner("carla");
        Long carla = users.idOf("carla");
        Chosen ofBen = chosen().orElseThrow();

        assertThat(ofBen.linkId()).isEqualTo(link);
        assertThat(next.of(carla)).isEmpty();
        assertThat(next.stillOpen(carla, ofBen.linkId(), ofBen.taskId())).isEmpty();
    }

    @Test
    void anAnswerGivenToATeacherDoesNotCountInTheOwnCourse() throws Exception {
        long task = task(exercise(run, 1), 1, 1);
        users.teacher("dora");
        Long withATeacher = asOwner()
                .queryForObject(
                        "INSERT INTO core.learning_link (link_kind, learner_user_id, teacher_user_id, study_language_id,"
                                + " started_at, level_decision_mode, adaptation_decision_mode, queue_decision_mode,"
                                + " public_code) SELECT 'with_teacher', learner_user_id, ?, study_language_id, started_at,"
                                + " 'system', 'system', 'system', 'K7WQM2XR23' FROM core.learning_link WHERE id = ?"
                                + " RETURNING id",
                        Long.class,
                        users.idOf("dora"),
                        link);

        data.answer(task, withATeacher, "correct");

        assertThat(chosen()).contains(new Chosen(link, task));
    }

    @Test
    void anEndedLinkGivesNothing() {
        Chosen before = new Chosen(link, task(exercise(run, 1), 1, 1));
        asOwner().update("UPDATE core.learning_link SET ended_at = started_at WHERE id = ?", link);

        assertThat(chosen()).isEmpty();
        assertThat(stillOpen(before)).isEmpty();
    }

    @Test
    void aTaskStillOpenComesWithWhatItsExerciseShares() {
        long exercise = exercise(run, 1);
        data.head(exercise, 1, "3", "Clothes", "Complete the sentences.");
        data.share(exercise, "{\"bank\": [{\"id\": \"w1\", \"text\": \"goes\"}]}");
        long task = task(exercise, 1, 1);

        StudyTask open = stillOpen(new Chosen(link, task)).orElseThrow();

        assertThat(open.exerciseCode()).isEqualTo(data.codeOfExercise(exercise));
        assertThat(open.typeCode()).isEqualTo("gap_bank");
        assertThat(open.instruction()).isEqualTo("Complete the sentences.");
        assertThat(open.sharedBody()).containsOnlyKeys("bank");
        assertThat(open.number()).isEqualTo(1);
        assertThat(open.text()).isEqualTo("She ___ home.");
        assertThat(open.body()).containsOnlyKeys("parts");
    }

    @Test
    void anExerciseWithoutAnInstructionAndABankGivesNothingInTheirPlace() {
        long task = task(exercise(run, 1), 1, 1);

        StudyTask open = stillOpen(new Chosen(link, task)).orElseThrow();

        assertThat(open.instruction()).isNull();
        assertThat(open.sharedBody()).isNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, MORE_THAN_ONE_PORTION})
    void theNumberOfQueriesDoesNotGrowWithTheTasksPassedBy(int passedBy) {
        long exercise = exercise(run, 1);
        for (int position = 1; position <= passedBy; position++) {
            data.answer(task(exercise, 1, position), link, "correct");
        }
        data.task(exercise, "She ___ home.", EXAMPLE, 1, passedBy + 1);
        task(exercise, 1, passedBy + 2);
        Statistics statistics =
                entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean before = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            assertThat(chosen()).isPresent();
            // The links of the learner, the answers and the tasks in their order, however many are passed by.
            assertThat(statistics.getPrepareStatementCount()).isEqualTo(3);
        } finally {
            statistics.setStatisticsEnabled(before);
        }
    }

    // While a part of the rows waits in the database, it keeps a cursor open for them.
    @Test
    void theTasksComeInPortions() {
        long exercise = exercise(run, 1);
        for (int position = 1; position <= MORE_THAN_ONE_PORTION; position++) {
            task(exercise, 1, position);
        }
        List<Integer> cursors = new ArrayList<>();

        studyTasks.first(
                List.of(courseOfTheLink()),
                TaskViews.SHOWN_TYPES,
                task -> cursors.add(application.queryForObject(
                        "SELECT count(*) FROM pg_cursors WHERE statement LIKE ?", Integer.class, "%core.task %")));

        assertThat(cursors).containsExactly(1);
    }

    private Long courseOfTheLink() {
        return asOwner().queryForObject("SELECT course_id FROM core.learning_link WHERE id = ?", Long.class, link);
    }

    private static void write(String body, long task) {
        asOwner().update("UPDATE core.task SET body = ?::jsonb WHERE id = ?", body, task);
    }

    private Optional<Chosen> chosen() {
        return next.of(ben)
                .map(choice -> new Chosen(choice.linkId(), choice.task().taskId()));
    }

    private Optional<StudyTask> stillOpen(Chosen choice) {
        return next.stillOpen(ben, choice.linkId(), choice.taskId());
    }

    private List<Long> answeredOneByOne() {
        List<Long> order = new ArrayList<>();
        for (var choice = chosen(); choice.isPresent(); choice = chosen()) {
            assertThat(choice.get().linkId()).isEqualTo(link);
            order.add(choice.get().taskId());
            data.answer(choice.get().taskId(), link, "correct");
            // Without this a task chosen twice would keep the loop going for ever.
            assertThat(order).doesNotHaveDuplicates();
        }
        return order;
    }

    private long materialInTheSameCourse(Instant uploadedAt) {
        long other = data.material(ben, "Another book", "A2", "parsed", uploadedAt);
        asOwner()
                .update(
                        "UPDATE core.material SET course_id = (SELECT course_id FROM core.learning_link WHERE id = ?)"
                                + " WHERE id = ?",
                        link,
                        other);
        return other;
    }

    private long exercise(long ofRun, int page) {
        long exercise = data.typedExercise(ofRun, "approved");
        data.head(exercise, page, null, null, "");
        return exercise;
    }

    private long task(long exercise, int page, int position) {
        return data.task(exercise, "She ___ home.", GAP, page, position);
    }
}
