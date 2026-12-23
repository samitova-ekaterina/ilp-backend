package io.github.samitovaekaterina.ilp.groups.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/** A learner with a teacher or with an own course; the history, answers and level belong to the link. */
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

    // Only a link without a teacher has a course; the database keeps the two together.
    @Column(name = "course_id")
    private Long courseId;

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

    private LearningLink(
            LinkKind kind,
            Long learnerUserId,
            Long studyLanguageId,
            String publicCode,
            Instant startedAt,
            DecisionMode everyChange) {
        this.kind = kind;
        this.learnerUserId = learnerUserId;
        this.studyLanguageId = studyLanguageId;
        this.publicCode = publicCode;
        this.startedAt = startedAt;
        this.levelDecisionMode = everyChange;
        this.adaptationDecisionMode = everyChange;
        this.queueDecisionMode = everyChange;
    }

    /**
     * Creates a link of a learner with a teacher. The user decides its changes, and the system changes nothing alone.
     */
    public static LearningLink withTeacher(
            Long learnerUserId, Long teacherUserId, Long studyLanguageId, String publicCode, Instant startedAt) {
        LearningLink link = new LearningLink(
                LinkKind.WITH_TEACHER, learnerUserId, studyLanguageId, publicCode, startedAt, DecisionMode.SELF);
        link.teacherUserId = teacherUserId;
        return link;
    }

    /** Creates a link of a learner with an own course. The system decides its changes, because no teacher does. */
    public static LearningLink withOwnCourse(
            Long learnerUserId, Long courseId, Long studyLanguageId, String publicCode, Instant startedAt) {
        LearningLink link = new LearningLink(
                LinkKind.SELF_DIRECTED, learnerUserId, studyLanguageId, publicCode, startedAt, DecisionMode.SYSTEM);
        link.courseId = courseId;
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

    public Long getCourseId() {
        return courseId;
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

    /** Lets an ended link go on. Also erases its last day of access after the end. */
    public void goOn() {
        endedAt = null;
        accessUntil = null;
    }

    public void end(Instant moment) {
        endedAt = moment;
    }
}
