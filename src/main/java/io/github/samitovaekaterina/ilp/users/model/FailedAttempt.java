package io.github.samitovaekaterina.ilp.users.model;

import io.github.samitovaekaterina.ilp.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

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

    /** One more failure at the given moment; a pause of zero length means that no pause follows it. */
    public void count(Instant moment, Duration pause) {
        failures++;
        lastFailureAt = moment;
        pausedUntil = pause.isZero() ? null : moment.plus(pause);
    }

    /** A count whose last failure is before the given moment starts anew, as if the row had been removed. */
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
