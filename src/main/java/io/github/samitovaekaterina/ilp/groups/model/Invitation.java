package io.github.samitovaekaterina.ilp.groups.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/** An invitation to join a group by its code; of the invitations of a group at most one is not revoked. */
@Entity
@Table(schema = "core", name = "invitation")
public class Invitation extends BaseEntity {

    // By its number, as the rows of other modules: an invitation is read without loading its group.
    @Column(name = "study_group_id", nullable = false)
    private Long studyGroupId;

    @Column(nullable = false, unique = true)
    private String code;

    @Column(name = "valid_until", nullable = false)
    private Instant validUntil;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    protected Invitation() {}

    public Invitation(Long studyGroupId, String code, Instant validUntil) {
        this.studyGroupId = studyGroupId;
        this.code = code;
        this.validUntil = validUntil;
    }

    public Long getStudyGroupId() {
        return studyGroupId;
    }

    public String getCode() {
        return code;
    }

    public Instant getValidUntil() {
        return validUntil;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }
}
