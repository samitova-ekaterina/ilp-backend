package io.github.samitovaekaterina.ilp.groups.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/** A group of learners of one teacher; a group studies one language. */
@Entity
@Table(schema = "core", name = "study_group")
public class StudyGroup extends BaseEntity {

    @Column(nullable = false)
    private String name;

    // Rows of other modules are referred to by their numbers, not by their table classes.
    @Column(name = "teacher_user_id", nullable = false)
    private Long teacherUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "study_language_id", nullable = false)
    private Long studyLanguageId;

    @Column(name = "public_code", nullable = false, unique = true)
    private String publicCode;

    protected StudyGroup() {}

    public StudyGroup(String name, Long teacherUserId, Long studyLanguageId, String publicCode, Instant createdAt) {
        this.name = name;
        this.teacherUserId = teacherUserId;
        this.studyLanguageId = studyLanguageId;
        this.publicCode = publicCode;
        this.createdAt = createdAt;
    }

    public String getName() {
        return name;
    }

    public Long getTeacherUserId() {
        return teacherUserId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Long getStudyLanguageId() {
        return studyLanguageId;
    }

    public String getPublicCode() {
        return publicCode;
    }

    public void rename(String name) {
        this.name = name;
    }
}
