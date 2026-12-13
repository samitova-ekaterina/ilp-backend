package io.github.samitovaekaterina.ilp.groups.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/** A learner with a teacher or with an own course: the history, the answers and the level belong to the link. */
@Entity
@Table(schema = "core", name = "learning_link")
public class LearningLink extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "link_kind", nullable = false)
    private LinkKind kind;

    @Column(name = "learner_user_id", nullable = false)
    private Long learnerUserId;

    @Column(name = "teacher_user_id")
    private Long teacherUserId;

    @Column(name = "study_language_id", nullable = false)
    private Long studyLanguageId;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "access_until")
    private LocalDate accessUntil;

    @Enumerated(EnumType.STRING)
    @Column(name = "level_decision_mode", nullable = false)
    private DecisionMode levelDecisionMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "adaptation_decision_mode", nullable = false)
    private DecisionMode adaptationDecisionMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "queue_decision_mode", nullable = false)
    private DecisionMode queueDecisionMode;

    @Column(name = "public_code", nullable = false, unique = true)
    private String publicCode;

    protected LearningLink() {}

    /** A new link of a learner with a teacher: the people decide its changes, the system changes nothing alone. */
    public static LearningLink withTeacher(
            Long learnerUserId, Long teacherUserId, Long studyLanguageId, String publicCode, Instant startedAt) {
        LearningLink link = new LearningLink();
        link.kind = LinkKind.WITH_TEACHER;
        link.learnerUserId = learnerUserId;
        link.teacherUserId = teacherUserId;
        link.studyLanguageId = studyLanguageId;
        link.publicCode = publicCode;
        link.startedAt = startedAt;
        link.levelDecisionMode = DecisionMode.SELF;
        link.adaptationDecisionMode = DecisionMode.SELF;
        link.queueDecisionMode = DecisionMode.SELF;
        return link;
    }

    public LinkKind getKind() {
        return kind;
    }

    public Long getLearnerUserId() {
        return learnerUserId;
    }

    public Long getTeacherUserId() {
        return teacherUserId;
    }

    public Long getStudyLanguageId() {
        return studyLanguageId;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public LocalDate getAccessUntil() {
        return accessUntil;
    }

    public DecisionMode getLevelDecisionMode() {
        return levelDecisionMode;
    }

    public DecisionMode getAdaptationDecisionMode() {
        return adaptationDecisionMode;
    }

    public DecisionMode getQueueDecisionMode() {
        return queueDecisionMode;
    }

    public String getPublicCode() {
        return publicCode;
    }

    /** The link that ended goes on: it has no end any more, and so no time of access after the end. */
    public void goOn() {
        endedAt = null;
        accessUntil = null;
    }

    /** No time of access after the end is given here: a link ends with its last membership. */
    public void end(Instant moment) {
        endedAt = moment;
    }
}
