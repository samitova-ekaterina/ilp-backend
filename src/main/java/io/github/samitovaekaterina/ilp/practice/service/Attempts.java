package io.github.samitovaekaterina.ilp.practice.service;

import io.github.samitovaekaterina.ilp.common.code.RandomCodes;
import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import io.github.samitovaekaterina.ilp.practice.model.CloseReason;
import io.github.samitovaekaterina.ilp.practice.model.TaskIssue;
import io.github.samitovaekaterina.ilp.practice.repository.TaskIssueRepository;
import java.time.Clock;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Gives a learner the tasks one by one, each to be answered before the next. */
@Service
public class Attempts {

    private static final String ONE_OPEN_ISSUE = "uq_task_issue__one_open";

    private final TaskIssueRepository issues;

    private final NextTask nextTask;

    private final RandomCodes randomCodes;

    private final Clock clock;

    private final TransactionTemplate transactions;

    public Attempts(
            TaskIssueRepository issues,
            NextTask nextTask,
            RandomCodes randomCodes,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.issues = issues;
        this.nextTask = nextTask;
        this.randomCodes = randomCodes;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /**
     * Gives the next task, or nothing when no task is left. Refuses a learner whose open task can still be answered.
     * An open task that cannot be answered any more is closed first, also when no other is left.
     */
    public Optional<Attempt> start(Long learnerId) {
        try {
            return transactions.execute(transaction -> {
                closeTheUnavailable(learnerId);
                return nextTask.of(learnerId).map(choice -> issued(learnerId, choice));
            });
        } catch (DataIntegrityViolationException e) {
            // Outside the operation: the refusal of the database has undone it.
            throw isIssuedByAnotherRequest(e) ? new RefusalException(ErrorCode.ATTEMPT_ALREADY_OPEN) : e;
        }
    }

    /** Gives the open task of a learner and changes nothing. Refuses one that cannot be answered any more as missing. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Attempt current(Long learnerId) {
        return issues.findByLearnerUserIdAndClosedAtIsNull(learnerId)
                .flatMap(issue -> nextTask.stillOpen(learnerId, issue.getLearningLinkId(), issue.getTaskId())
                        .map(task -> new Attempt(issue.getPublicCode(), issue.getIssuedAt(), TaskViews.of(task))))
                .orElseThrow(() -> new RefusalException(ErrorCode.ATTEMPT_NOT_FOUND));
    }

    private void closeTheUnavailable(Long learnerId) {
        TaskIssue open = issues.findIdOfTheOpen(learnerId)
                .flatMap(issues::lockById)
                // Another request may have closed it during the wait for the lock.
                .filter(issue -> issue.getClosedAt() == null)
                .orElse(null);
        if (open == null) {
            return;
        }
        if (nextTask.stillOpen(learnerId, open.getLearningLinkId(), open.getTaskId())
                .isPresent()) {
            throw new RefusalException(ErrorCode.ATTEMPT_ALREADY_OPEN);
        }
        open.close(CloseReason.WITHDRAWN, clock.instant());
    }

    private Attempt issued(Long learnerId, NextTask.Choice choice) {
        // This question also writes the closing above to the database: an insert alone would go before it.
        String publicCode = randomCodes.free(randomCodes::publicCode, issues::existsByPublicCode);
        TaskIssue issue = issues.save(new TaskIssue(
                publicCode, choice.linkId(), learnerId, choice.task().taskId(), clock.instant()));
        return new Attempt(publicCode, issue.getIssuedAt(), TaskViews.of(choice.task()));
    }

    private static boolean isIssuedByAnotherRequest(DataIntegrityViolationException refusal) {
        return refusal.getCause() instanceof ConstraintViolationException violation
                && ONE_OPEN_ISSUE.equals(violation.getConstraintName());
    }
}
