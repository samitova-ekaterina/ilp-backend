package io.github.samitovaekaterina.ilp.reference.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import org.hibernate.annotations.Immutable;

/** A version of the policy: its number, its first day in force and its text. */
@Entity
@Immutable
@Table(schema = "core", name = "policy_version")
public class PolicyVersion extends BaseEntity {

    @Column(name = "version_number", nullable = false, unique = true)
    private String versionNumber;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "policy_text", nullable = false)
    private String policyText;

    protected PolicyVersion() {}

    public String getVersionNumber() {
        return versionNumber;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public String getPolicyText() {
        return policyText;
    }
}
