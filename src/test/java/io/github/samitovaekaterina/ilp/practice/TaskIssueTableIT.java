package io.github.samitovaekaterina.ilp.practice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.TestUsers;
import io.github.samitovaekaterina.ilp.materials.LibraryData;
import io.github.samitovaekaterina.ilp.practice.model.CloseReason;
import io.github.samitovaekaterina.ilp.practice.model.TaskIssue;
import io.github.samitovaekaterina.ilp.practice.repository.TaskIssueRepository;
import io.github.samitovaekaterina.ilp.reference.AddedLanguages;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class TaskIssueTableIT extends IntegrationTestBase {

    private static final Instant UPLOADED = Instant.parse("2026-12-01T10:15:30Z");

    private static final Instant ISSUED = Instant.parse("2026-12-02T08:00:00.123456Z");

    private static final Instant CLOSED = Instant.parse("2026-12-02T08:00:40Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TaskIssueRepository issues;

    @Autowired
    private PlatformTransactionManager transactionManager;

    // The account of the application, with its rights and no more.
    @Autowired
    private JdbcTemplate application;

    private final LibraryData library = new LibraryData(asOwner());

    private final AddedLanguages languages = new AddedLanguages(asOwner());

    private TestUsers users;

    private TransactionTemplate transaction;

    private Learner ben;

    @BeforeEach
    void aLearnerWithTwoTasks() throws Exception {
        users = new TestUsers(mockMvc, "task-issue-table.test");
        transaction = new TransactionTemplate(transactionManager);
        ben = learner("ben");
    }

    @AfterEach
    void removeTheUsers() {
        users.removeAll();
        languages.removeAll();
    }

    @Test
    void anOpenIssueIsReadAsItWasWritten() {
        issues.save(issueOf(ben, ben.firstTask(), "K7WQM2XR23"));

        TaskIssue read =
                issues.findByLearnerUserIdAndClosedAtIsNull(ben.userId()).orElseThrow();

        assertThat(read.getPublicCode()).isEqualTo("K7WQM2XR23");
        assertThat(read.getLearningLinkId()).isEqualTo(ben.linkId());
        assertThat(read.getLearnerUserId()).isEqualTo(ben.userId());
        assertThat(read.getTaskId()).isEqualTo(ben.firstTask());
        assertThat(read.getIssuedAt()).isEqualTo(ISSUED);
        assertThat(read.getClosedAt()).isNull();
        assertThat(read.getCloseReason()).isNull();
    }

    @Test
    void aSecondOpenIssueOfALearnerIsRefusedAndAnotherLearnerHasAnOwnOne() throws Exception {
        Learner carla = learner("carla");
        issues.save(issueOf(ben, ben.firstTask(), "K7WQM2XR23"));

        TaskIssue second = issueOf(ben, ben.secondTask(), "K7WQM2XR24");
        assertThatThrownBy(() -> issues.save(second))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_task_issue__one_open");
        issues.save(issueOf(carla, carla.firstTask(), "K7WQM2XR25"));
        assertThat(issues.findByLearnerUserIdAndClosedAtIsNull(carla.userId())).isPresent();
    }

    @Test
    void aSecondOpenIssueIsRefusedAlsoInAnotherLearningLinkOfTheLearner() {
        long material = library.material(ben.userId(), "Unit 2", "B1", "parsed", UPLOADED);
        languages.openForMaterials("ru");
        library.inLanguage(material, "ru");
        library.placeInAnOwnCourse(material);
        long link = library.selfDirectedLink(material);
        long task = library.task(library.typedExercise(library.run(material, UPLOADED, "completed"), "approved"));
        issues.save(issueOf(ben, ben.firstTask(), "K7WQM2XR23"));

        TaskIssue second = new TaskIssue("K7WQM2XR24", link, ben.userId(), task, ISSUED);

        assertThatThrownBy(() -> issues.save(second)).hasMessageContaining("uq_task_issue__one_open");
    }

    @Test
    void theNumberOfTheOpenIssueIsFoundAmongClosedOnes() {
        issues.save(issueOf(ben, ben.firstTask(), "K7WQM2XR23"));
        change("closed_at = issued_at, close_reason = 'answered'");
        assertThat(issues.findIdOfTheOpen(ben.userId())).isEmpty();

        TaskIssue open = issues.save(issueOf(ben, ben.secondTask(), "K7WQM2XR24"));

        assertThat(issues.findIdOfTheOpen(ben.userId())).contains(open.getId());
    }

    // Hibernate writes new rows before changed ones. The question about the code between the two writes the closing
    // first; without it the index refuses the new issue.
    @Test
    void anIssueIsClosedAndTheNextOneOpenedInOneOperation() {
        issues.save(issueOf(ben, ben.firstTask(), "K7WQM2XR23"));

        transaction.executeWithoutResult(status -> {
            Long openId = issues.findIdOfTheOpen(ben.userId()).orElseThrow();
            issues.lockById(openId).orElseThrow().close(CloseReason.WITHDRAWN, CLOSED);
            assertThat(issues.existsByPublicCode("K7WQM2XR24")).isFalse();
            issues.save(issueOf(ben, ben.secondTask(), "K7WQM2XR24"));
        });

        assertThat(issues.findByLearnerUserIdAndClosedAtIsNull(ben.userId()))
                .get()
                .extracting(TaskIssue::getTaskId)
                .isEqualTo(ben.secondTask());
        assertThat(asOwner()
                        .queryForMap(
                                "SELECT closed_at, close_reason FROM core.task_issue WHERE public_code = 'K7WQM2XR23'"))
                .containsEntry("closed_at", Timestamp.from(CLOSED))
                .containsEntry("close_reason", "withdrawn");
    }

    @Test
    void aTakenCodeIsFoundAndRefused() throws Exception {
        Learner carla = learner("carla");
        issues.save(issueOf(ben, ben.firstTask(), "K7WQM2XR23"));

        assertThat(issues.existsByPublicCode("K7WQM2XR23")).isTrue();
        TaskIssue sameCode = issueOf(carla, carla.firstTask(), "K7WQM2XR23");
        assertThatThrownBy(() -> issues.save(sameCode)).hasMessageContaining("uq_task_issue__public_code");
    }

    @Test
    void aCodeOfAnotherFormIsRefused() {
        // 0, 1, I, L, O and small letters are not in the alphabet; the length is ten.
        List<String> wrong = new ArrayList<>(List.of("K7WQM2XR2", "K7WQM2XR234"));
        "01ILOa".chars().forEach(sign -> wrong.add("K7WQM2XR2" + (char) sign));
        for (String code : wrong) {
            TaskIssue issue = issueOf(ben, ben.firstTask(), code);
            assertThatThrownBy(() -> issues.save(issue)).as(code).hasMessageContaining("ck_task_issue__public_code");
        }
    }

    @Test
    void anIssueByTheLinkOfAnotherLearnerIsRefused() throws Exception {
        Learner carla = learner("carla");

        TaskIssue strange = new TaskIssue("K7WQM2XR23", carla.linkId(), ben.userId(), ben.firstTask(), ISSUED);

        assertThatThrownBy(() -> issues.save(strange)).hasMessageContaining("fk_task_issue__learning_link_learner");
    }

    @Test
    void aClosedIssueHasAMomentAKnownReasonAndIsNotClosedBeforeItWasIssued() {
        issues.save(issueOf(ben, ben.firstTask(), "K7WQM2XR23"));

        assertRefused("closed_at = issued_at", "ck_task_issue__closed_has_reason");
        assertRefused("close_reason = 'answered'", "ck_task_issue__closed_has_reason");
        assertRefused("closed_at = issued_at, close_reason = 'not_answered'", "ck_task_issue__close_reason");
        assertRefused(
                "closed_at = issued_at - INTERVAL '1 microsecond', close_reason = 'answered'",
                "ck_task_issue__closed_after_issued");
        assertThatCode(() -> change("closed_at = issued_at, close_reason = 'answered'"))
                .doesNotThrowAnyException();
    }

    @Test
    void theApplicationCannotDeleteAnIssueAndTheReadingRoleOnlyReads() {
        issues.save(issueOf(ben, ben.firstTask(), "K7WQM2XR23"));

        assertThatThrownBy(() -> application.update("DELETE FROM core.task_issue"))
                .isInstanceOf(DataAccessException.class)
                .rootCause()
                .hasMessageContaining("permission denied");
        for (String right : new String[] {"SELECT", "INSERT", "UPDATE", "DELETE"}) {
            assertThat(asOwner()
                            .queryForObject(
                                    "SELECT has_table_privilege('ilp_read', 'core.task_issue', ?)",
                                    Boolean.class,
                                    right))
                    .as(right)
                    .isEqualTo("SELECT".equals(right));
        }
    }

    @Test
    void anIssueGoesAwayWithItsLearningLinkAndWithItsTask() {
        issues.save(issueOf(ben, ben.firstTask(), "K7WQM2XR23"));
        asOwner().update("DELETE FROM core.task WHERE id = ?", ben.firstTask());
        assertThat(issues.existsByPublicCode("K7WQM2XR23")).isFalse();

        issues.save(issueOf(ben, ben.secondTask(), "K7WQM2XR24"));
        asOwner().update("DELETE FROM core.learning_link WHERE id = ?", ben.linkId());
        assertThat(issues.existsByPublicCode("K7WQM2XR24")).isFalse();
    }

    private Learner learner(String name) throws Exception {
        users.learner(name);
        Long userId = users.idOf(name);
        long material = library.material(userId, "Unit 1", "B1", "parsed", UPLOADED);
        library.placeInAnOwnCourse(material);
        long link = library.selfDirectedLink(material);
        long exercise = library.typedExercise(library.run(material, UPLOADED, "completed"), "approved");
        return new Learner(userId, link, library.task(exercise), library.task(exercise));
    }

    private static TaskIssue issueOf(Learner learner, Long taskId, String code) {
        return new TaskIssue(code, learner.linkId(), learner.userId(), taskId, ISSUED);
    }

    private static void assertRefused(String change, String rule) {
        assertThatThrownBy(() -> change(change)).as(change).hasMessageContaining(rule);
    }

    private static void change(String values) {
        asOwner().update("UPDATE core.task_issue SET " + values + " WHERE public_code = 'K7WQM2XR23'");
    }

    private record Learner(Long userId, Long linkId, Long firstTask, Long secondTask) {}
}
