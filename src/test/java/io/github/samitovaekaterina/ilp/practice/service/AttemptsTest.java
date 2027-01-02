package io.github.samitovaekaterina.ilp.practice.service;

import static io.github.samitovaekaterina.ilp.practice.service.TestPractice.EXAMPLE;
import static io.github.samitovaekaterina.ilp.practice.service.TestPractice.GAP;
import static io.github.samitovaekaterina.ilp.practice.service.TestPractice.LEARNER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.practice.model.CloseReason;
import io.github.samitovaekaterina.ilp.practice.model.TaskIssue;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

class AttemptsTest {

    private final TestPractice practice = new TestPractice();

    private final Attempts attempts = practice.attempts();

    private final Instant now = practice.clock.instant();

    @Test
    void theFirstTaskIsGivenInTheLinkOfTheCourse() {
        // Numbers unlike the one of the link, or one could stand for the other unnoticed.
        practice.tasks.put(11L, GAP);
        practice.tasks.put(12L, GAP);

        Attempt attempt = attempts.start(LEARNER).orElseThrow();

        TaskIssue issue = practice.issues.getFirst();
        assertThat(attempt.publicCode()).isEqualTo(issue.getPublicCode()).hasSize(10);
        assertThat(attempt.issuedAt()).isEqualTo(now);
        assertThat(attempt.task().number()).isEqualTo(11);
        assertThat(issue.getTaskId()).isEqualTo(11);
        assertThat(issue.getLearningLinkId()).isEqualTo(practice.link.getId());
        assertThat(issue.getLearnerUserId()).isEqualTo(LEARNER);
        assertThat(issue.getIssuedAt()).isEqualTo(now);
        assertThat(attempts.current(LEARNER)).isEqualTo(attempt);
    }

    @Test
    void anAnsweredTaskAndOneHiddenJustNowArePassedBy() {
        practice.tasks.put(1L, GAP);
        practice.tasks.put(2L, EXAMPLE);
        practice.tasks.put(3L, GAP);
        practice.tasks.put(4L, GAP);
        practice.answered.add(1L);
        practice.hiddenJustNow.add(3L);

        assertThat(attempts.start(LEARNER).orElseThrow().task().number()).isEqualTo(4);
        assertThat(practice.readAsAWhole).containsExactly(3L, 4L);
    }

    @Test
    void aTaskMadeAnExampleJustNowIsPassedBy() {
        practice.tasks.put(1L, GAP);
        practice.tasks.put(2L, GAP);
        practice.correctedJustNow.put(1L, EXAMPLE);

        assertThat(attempts.start(LEARNER).orElseThrow().task().number()).isEqualTo(2);
    }

    @Test
    void nothingIsGivenWithoutATaskAndWithoutACourse() {
        assertThat(attempts.start(LEARNER)).isEmpty();
        assertThat(attempts.start(LEARNER + 1)).isEmpty();
        assertThat(practice.issues).isEmpty();
    }

    @Test
    void anOpenTaskThatCanBeAnsweredStaysOpen() {
        practice.tasks.put(1L, GAP);
        attempts.start(LEARNER);

        assertThat(refusalOfTheStart()).isEqualTo(ErrorCode.ATTEMPT_ALREADY_OPEN);

        assertThat(practice.issues)
                .singleElement()
                .extracting(TaskIssue::getClosedAt)
                .isNull();
    }

    // The closing must be in the database before the row: the question about the code sends it there.
    @Test
    void anUnavailableTaskIsClosedUnderTheLockAndBeforeTheNextRow() {
        practice.tasks.put(1L, GAP);
        practice.tasks.put(2L, GAP);
        attempts.start(LEARNER);
        practice.tasks.put(1L, EXAMPLE);
        practice.clock.advance(Duration.ofMinutes(5));
        practice.steps.clear();

        Attempt next = attempts.start(LEARNER).orElseThrow();

        assertThat(next.task().number()).isEqualTo(2);
        assertThat(practice.steps).containsExactly("begin", "number", "lock", "time", "code", "time", "row", "commit");
        TaskIssue closed = practice.issues.getFirst();
        assertThat(closed.getCloseReason()).isEqualTo(CloseReason.WITHDRAWN);
        assertThat(closed.getClosedAt()).isEqualTo(now.plus(Duration.ofMinutes(5)));
    }

    @Test
    void aFailureAfterTheClosingEndsTheWholeOperation() {
        practice.tasks.put(1L, GAP);
        practice.tasks.put(2L, GAP);
        attempts.start(LEARNER);
        practice.tasks.put(1L, EXAMPLE);
        practice.refusalOfTheRow = refusedBy("uq_task_issue__one_open");
        practice.steps.clear();

        assertThat(refusalOfTheStart()).isEqualTo(ErrorCode.ATTEMPT_ALREADY_OPEN);

        assertThat(practice.steps)
                .containsExactly("begin", "number", "lock", "time", "code", "time", "row", "rollback");
    }

    @Test
    void aTaskClosedByAnotherRequestDuringTheWaitKeepsItsReason() {
        practice.tasks.put(1L, GAP);
        practice.tasks.put(2L, GAP);
        attempts.start(LEARNER);
        practice.atTheLock = () -> {
            practice.issues.getFirst().close(CloseReason.ANSWERED, now);
            practice.answered.add(1L);
        };

        assertThat(attempts.start(LEARNER).orElseThrow().task().number()).isEqualTo(2);

        assertThat(practice.issues.getFirst().getCloseReason()).isEqualTo(CloseReason.ANSWERED);
    }

    @Test
    void onlyTheRefusalOfASecondOpenTaskIsAnsweredAsOne() {
        practice.tasks.put(1L, GAP);
        practice.refusalOfTheRow = refusedBy("uq_task_issue__one_open");
        assertThat(refusalOfTheStart()).isEqualTo(ErrorCode.ATTEMPT_ALREADY_OPEN);

        practice.refusalOfTheRow = refusedBy("uq_task_issue__public_code");
        assertThatThrownBy(() -> attempts.start(LEARNER)).isSameAs(practice.refusalOfTheRow);

        practice.refusalOfTheRow = new DataIntegrityViolationException("without a cause");
        assertThatThrownBy(() -> attempts.start(LEARNER)).isSameAs(practice.refusalOfTheRow);
    }

    @Test
    void anOpenTaskThatCannotBeAnsweredAnyMoreIsMissingAndStaysAsItWas() {
        practice.tasks.put(1L, GAP);
        attempts.start(LEARNER);
        practice.tasks.put(1L, EXAMPLE);

        assertThat(refusalOfTheReading(LEARNER)).isEqualTo(ErrorCode.ATTEMPT_NOT_FOUND);
        practice.tasks.remove(1L);
        assertThat(refusalOfTheReading(LEARNER)).isEqualTo(ErrorCode.ATTEMPT_NOT_FOUND);

        assertThat(practice.issues.getFirst().getClosedAt()).isNull();
    }

    @Test
    void aTaskOfALinkThatHasEndedIsMissing() {
        practice.tasks.put(1L, GAP);
        attempts.start(LEARNER);
        // Another open link of the same learner must not answer for the ended one.
        practice.groups.savedLinks.clear();
        practice.groups.selfDirectedLinkOf(LEARNER, "FFFFFFFFFF");

        assertThat(refusalOfTheReading(LEARNER)).isEqualTo(ErrorCode.ATTEMPT_NOT_FOUND);
    }

    @Test
    void aTaskOfAnotherLearnerIsMissing() {
        practice.tasks.put(1L, GAP);
        attempts.start(LEARNER);

        assertThat(refusalOfTheReading(LEARNER + 1)).isEqualTo(ErrorCode.ATTEMPT_NOT_FOUND);
    }

    // At the usual level each read would see a moment of its own.
    @Test
    void theReadsSeeOneSnapshotOfTheDatabase() throws NoSuchMethodException {
        Transactional reading = Attempts.class.getMethod("current", Long.class).getAnnotation(Transactional.class);

        assertThat(reading.isolation()).isEqualTo(Isolation.REPEATABLE_READ);
        assertThat(reading.readOnly()).isTrue();
    }

    private static DataIntegrityViolationException refusedBy(String constraint) {
        return new DataIntegrityViolationException(
                "refused", new ConstraintViolationException("refused", new SQLException(), constraint));
    }

    private ErrorCode refusalOfTheStart() {
        return catchThrowableOfType(RefusalException.class, () -> attempts.start(LEARNER))
                .getErrorCode();
    }

    private ErrorCode refusalOfTheReading(long learner) {
        return catchThrowableOfType(RefusalException.class, () -> attempts.current(learner))
                .getErrorCode();
    }
}
