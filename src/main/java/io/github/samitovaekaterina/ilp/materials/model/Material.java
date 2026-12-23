package io.github.samitovaekaterina.ilp.materials.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;

/** An uploaded PDF learning material; the file itself lies in the file storage. */
@Entity
@Table(schema = "core", name = "material")
public class Material extends BaseEntity {

    // Empty when the account was erased and the material is kept for the learners.
    @Column(name = "owner_user_id")
    private Long ownerUserId;

    @Column(nullable = false)
    private String name;

    @Embedded
    private MaterialFile file;

    // Rows of other modules are referred to by their numbers, not by their table classes.
    @Column(name = "cefr_level_id")
    private Long cefrLevelId;

    @Column(name = "study_language_id", nullable = false)
    private Long studyLanguageId;

    @Enumerated(EnumType.STRING)
    @Column(name = "processing_status", nullable = false)
    private ProcessingStatus processingStatus;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt;

    @Column(name = "rights_confirmed_at", nullable = false)
    private Instant rightsConfirmedAt;

    // Empty for a material of a teacher: only a material for oneself lies in a course.
    @Column(name = "course_id")
    private Long courseId;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @Column(name = "public_code", nullable = false, unique = true)
    private String publicCode;

    protected Material() {}

    /** Creates a material that waits for parsing. The right to upload it is confirmed at the moment of the upload. */
    public Material(
            Long ownerUserId,
            String name,
            MaterialFile file,
            Long studyLanguageId,
            Long cefrLevelId,
            String publicCode,
            Instant uploadedAt) {
        this.ownerUserId = ownerUserId;
        this.name = name;
        this.file = file;
        this.studyLanguageId = studyLanguageId;
        this.cefrLevelId = cefrLevelId;
        this.publicCode = publicCode;
        this.uploadedAt = uploadedAt;
        this.rightsConfirmedAt = uploadedAt;
        this.processingStatus = ProcessingStatus.PROCESSING;
    }

    public Long getOwnerUserId() {
        return ownerUserId;
    }

    public String getName() {
        return name;
    }

    public MaterialFile getFile() {
        return file;
    }

    public Long getCefrLevelId() {
        return cefrLevelId;
    }

    public Long getStudyLanguageId() {
        return studyLanguageId;
    }

    public ProcessingStatus getProcessingStatus() {
        return processingStatus;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }

    public Instant getRightsConfirmedAt() {
        return rightsConfirmedAt;
    }

    public Long getCourseId() {
        return courseId;
    }

    public Instant getArchivedAt() {
        return archivedAt;
    }

    public String getPublicCode() {
        return publicCode;
    }

    public void placeInCourse(Long courseId) {
        this.courseId = courseId;
    }
}
