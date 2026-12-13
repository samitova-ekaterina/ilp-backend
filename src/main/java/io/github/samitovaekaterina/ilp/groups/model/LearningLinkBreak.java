package io.github.samitovaekaterina.ilp.groups.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/** The time a learning link with a teacher stood still: from its end to the joining that let it go on. */
@Entity
@Table(schema = "core", name = "learning_link_break")
public class LearningLinkBreak extends BaseEntity {

    @Column(name = "learning_link_id", nullable = false)
    private Long learningLinkId;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at", nullable = false)
    private Instant endedAt;

    protected LearningLinkBreak() {}

    public LearningLinkBreak(Long learningLinkId, Instant startedAt, Instant endedAt) {
        this.learningLinkId = learningLinkId;
        this.startedAt = startedAt;
        this.endedAt = endedAt;
    }

    public Long getLearningLinkId() {
        return learningLinkId;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getEndedAt() {
        return endedAt;
    }
}
