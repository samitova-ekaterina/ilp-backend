package io.github.samitovaekaterina.ilp.practice.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** An answer of a learner to a task, only as far as it tells that the task is answered. */
@Entity
@Immutable
@Table(schema = "core", name = "answer")
public class Answer extends BaseEntity {

    @Column(name = "task_id", nullable = false)
    private Long taskId;

    @Column(name = "learning_link_id", nullable = false)
    private Long learningLinkId;

    protected Answer() {}
}
