package io.github.samitovaekaterina.ilp.reference.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** A country a person may come from, with its age of consent. */
@Entity
@Immutable
@Table(schema = "core", name = "country")
public class Country extends BaseEntity {

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String code;

    @Column(name = "consent_age", nullable = false)
    private int consentAge;

    protected Country() {}

    public String getName() {
        return name;
    }

    public String getCode() {
        return code;
    }

    public int getConsentAge() {
        return consentAge;
    }
}
