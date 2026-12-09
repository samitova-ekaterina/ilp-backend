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

/** A link sent in a letter. Only the hash of its value is kept: a copy of the database opens no link. */
@Entity
@Table(schema = "core", name = "one_time_link")
public class OneTimeLink extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "app_user_id", nullable = false)
    private AppUser appUser;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LinkPurpose purpose;

    @Column(name = "token_hash", nullable = false, unique = true)
    private String tokenHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    protected OneTimeLink() {}

    public OneTimeLink(AppUser appUser, LinkPurpose purpose, String tokenHash, Instant createdAt, Instant expiresAt) {
        this.appUser = appUser;
        this.purpose = purpose;
        this.tokenHash = tokenHash;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public AppUser getAppUser() {
        return appUser;
    }

    public LinkPurpose getPurpose() {
        return purpose;
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    /** The link works before this moment of its lifetime and no longer at it. */
    public boolean isExpiredAt(Instant moment) {
        return !moment.isBefore(expiresAt);
    }

    /** The link has done its work, or a newer one has taken its place: it opens nothing any more. */
    public void use(Instant moment) {
        usedAt = moment;
    }
}
