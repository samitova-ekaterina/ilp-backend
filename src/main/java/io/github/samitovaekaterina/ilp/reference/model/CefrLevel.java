package io.github.samitovaekaterina.ilp.reference.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** A level of language proficiency, from A1 to C2. */
@Entity
@Immutable
@Table(schema = "core", name = "cefr_level")
public class CefrLevel extends BaseEntity {

    @Column(nullable = false, unique = true)
    private String name;

    @Column(name = "sort_order", nullable = false, unique = true)
    private int sortOrder;

    protected CefrLevel() {}

    public String getName() {
        return name;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
