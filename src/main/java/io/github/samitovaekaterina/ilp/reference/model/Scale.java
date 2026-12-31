package io.github.samitovaekaterina.ilp.reference.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** A skill scale on which the level of a learner is measured and which an exercise trains. */
@Entity
@Immutable
@Table(schema = "core", name = "scale")
public class Scale extends BaseEntity {

    // A plain word, not an enumeration: the database keeps no list of the allowed words for this column.
    @Column(nullable = false, unique = true)
    private String code;

    protected Scale() {}

    public String getCode() {
        return code;
    }
}
