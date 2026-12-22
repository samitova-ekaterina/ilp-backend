package io.github.samitovaekaterina.ilp.reference.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** A reason why a place of a parsed material is shown to its author as doubtful. */
@Entity
@Immutable
@Table(schema = "core", name = "flag_reason")
public class FlagReason extends BaseEntity {

    @Column(nullable = false, unique = true)
    private String code;

    @Column(nullable = false, unique = true)
    private String name;

    protected FlagReason() {}

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }
}
