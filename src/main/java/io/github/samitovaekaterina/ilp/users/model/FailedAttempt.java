package io.github.samitovaekaterina.ilp.users.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

/** The count of failures in a row for one address and one kind of attempt, with the pause it brought. */
@Entity
@Table(schema = "core", name = "failed_attempt")
public class FailedAttempt extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "attempt_kind", nullable = false)
    private AttemptKind kind;

    @Column(name = "subject_hash", nullable = false)
    private String subjectHash;

    @Column(nullable = false)
    private int failures;

    @Column(name = "paused_until")
    private Instant pausedUntil;

    @Column(name = "last_failure_at", nullable = false)
    private Instant lastFailureAt;

    protected FailedAttempt() {}

    public FailedAttempt(AttemptKind kind, String subjectHash) {
        this.kind = kind;
        this.subjectHash = subjectHash;
    }

    /** Counts one more failure at the given moment. A pause of zero length means that no pause follows the failure. */
    public void count(Instant moment, Duration pause) {
        failures++;
        lastFailureAt = moment;
        pausedUntil = pause.isZero() ? null : moment.plus(pause);
    }

    public void startAnewIfLastFailureBefore(Instant moment) {
        if (lastFailureAt.isBefore(moment)) {
            failures = 0;
            pausedUntil = null;
        }
    }

    public boolean isPausedAt(Instant moment) {
        return pausedUntil != null && pausedUntil.isAfter(moment);
    }

    public int getFailures() {
        return failures;
    }

    public Instant getPausedUntil() {
        return pausedUntil;
    }
}
