package io.github.samitovaekaterina.ilp.practice.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import org.springframework.util.Assert;

/** A task given to a learner to answer; a learner has at most one that is open. */
@Entity
@Table(schema = "core", name = "task_issue")
public class TaskIssue extends BaseEntity {

    @Column(name = "public_code", nullable = false, unique = true)
    private String publicCode;

    // The link, the learner and the task are rows of other modules, referred to by their numbers.
    @Column(name = "learning_link_id", nullable = false)
    private Long learningLinkId;

    @Column(name = "learner_user_id", nullable = false)
    private Long learnerUserId;

    @Column(name = "task_id", nullable = false)
    private Long taskId;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "close_reason")
    private CloseReason closeReason;

    protected TaskIssue() {}

    /** Creates an open issue. Expects the learner to be the one of the link. */
    public TaskIssue(String publicCode, Long learningLinkId, Long learnerUserId, Long taskId, Instant issuedAt) {
        this.publicCode = publicCode;
        this.learningLinkId = learningLinkId;
        this.learnerUserId = learnerUserId;
        this.taskId = taskId;
        this.issuedAt = issuedAt;
    }

    /** Closes the issue for good. Refuses one that is closed already. */
    public void close(CloseReason reason, Instant at) {
        Assert.state(closedAt == null, "The issue is closed already");
        this.closeReason = reason;
        // A clock set back meanwhile must not end in a refusal of the database.
        this.closedAt = at.isBefore(issuedAt) ? issuedAt : at;
    }

    public String getPublicCode() {
        return publicCode;
    }

    public Long getLearningLinkId() {
        return learningLinkId;
    }

    public Long getLearnerUserId() {
        return learnerUserId;
    }

    public Long getTaskId() {
        return taskId;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public CloseReason getCloseReason() {
        return closeReason;
    }
}
