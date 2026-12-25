package io.github.samitovaekaterina.ilp.groups.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/** The own course of a learner who learns without a teacher: the materials of one language. */
@Entity
@Table(schema = "core", name = "course")
public class Course extends BaseEntity {

    @Column(nullable = false)
    private String name;

    @Column(name = "owner_user_id", nullable = false)
    private Long ownerUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Course() {}

    public Course(String name, Long ownerUserId, Instant createdAt) {
        this.name = name;
        this.ownerUserId = ownerUserId;
        this.createdAt = createdAt;
    }

    public String getName() {
        return name;
    }

    public Long getOwnerUserId() {
        return ownerUserId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
