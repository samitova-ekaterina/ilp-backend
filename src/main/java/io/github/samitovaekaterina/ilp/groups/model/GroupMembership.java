package io.github.samitovaekaterina.ilp.groups.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/** A learning link in a group; a membership that ended keeps its row as history. */
@Entity
@Table(schema = "core", name = "group_membership")
public class GroupMembership extends BaseEntity {

    @Column(name = "learning_link_id", nullable = false)
    private Long learningLinkId;

    @Column(name = "study_group_id", nullable = false)
    private Long studyGroupId;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    @Column(name = "left_at")
    private Instant leftAt;

    protected GroupMembership() {}

    public GroupMembership(Long learningLinkId, Long studyGroupId, Instant joinedAt) {
        this.learningLinkId = learningLinkId;
        this.studyGroupId = studyGroupId;
        this.joinedAt = joinedAt;
    }

    public Long getLearningLinkId() {
        return learningLinkId;
    }

    public Long getStudyGroupId() {
        return studyGroupId;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }

    public Instant getLeftAt() {
        return leftAt;
    }

    public void leave(Instant moment) {
        leftAt = moment;
    }
}
