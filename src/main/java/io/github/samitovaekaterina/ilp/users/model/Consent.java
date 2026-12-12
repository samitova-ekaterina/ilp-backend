package io.github.samitovaekaterina.ilp.users.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/** A consent of a person to a version of the policy: the main one or the one to statistics. */
@Entity
@Table(schema = "core", name = "consent")
public class Consent extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "app_user_id", nullable = false)
    private AppUser appUser;

    @Enumerated(EnumType.STRING)
    @Column(name = "consent_kind", nullable = false)
    private ConsentKind consentKind;

    @Column(name = "given_at", nullable = false)
    private Instant givenAt;

    // A row of another module is referred to by its number, not by its table class.
    @Column(name = "policy_version_id", nullable = false)
    private Long policyVersionId;

    // A withdrawn consent stays as history; only this moment is added to it.
    @Column(name = "withdrawn_at")
    private Instant withdrawnAt;

    protected Consent() {}

    public Consent(AppUser appUser, ConsentKind consentKind, Instant givenAt, Long policyVersionId) {
        this.appUser = appUser;
        this.consentKind = consentKind;
        this.givenAt = givenAt;
        this.policyVersionId = policyVersionId;
    }

    public ConsentKind getConsentKind() {
        return consentKind;
    }
}
