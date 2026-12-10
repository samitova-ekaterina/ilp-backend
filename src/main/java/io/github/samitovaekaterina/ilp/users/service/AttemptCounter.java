package io.github.samitovaekaterina.ilp.users.service;

import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import io.github.samitovaekaterina.ilp.users.model.FailedAttempt;
import io.github.samitovaekaterina.ilp.users.repository.FailedAttemptRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Counts failed attempts for an address and tells when a pause is on. */
@Service
public class AttemptCounter {

    private final FailedAttemptRepository failedAttemptRepository;

    private final TransactionTemplate transaction;

    private final AttemptSettings settings;

    private final Clock clock;

    public AttemptCounter(
            FailedAttemptRepository failedAttemptRepository,
            PlatformTransactionManager transactionManager,
            AttemptSettings settings,
            Clock clock) {
        this.failedAttemptRepository = failedAttemptRepository;
        this.transaction = new TransactionTemplate(transactionManager);
        this.settings = settings;
        this.clock = clock;
    }

    /**
     * Counts one more attempt, or tells how long to wait when a pause is on. The attempt is counted before it is
     * checked: requests that come at once cannot all be checked before the first of them is counted.
     */
    public Optional<Duration> tryAttempt(AttemptKind kind, String address) {
        String hash = Sha256.hex(address);
        try {
            return transaction.execute(status -> attempt(kind, hash));
        } catch (DataIntegrityViolationException rowAddedByAnotherRequest) {
            // Two first attempts for one address at once: the other request has added the row, this one finds it now.
            return transaction.execute(status -> attempt(kind, hash));
        }
    }

    private Optional<Duration> attempt(AttemptKind kind, String hash) {
        Optional<FailedAttempt> found = failedAttemptRepository.findByKindAndSubjectHash(kind, hash);
        // Read after the wait for the row: a request that has waited is judged by the time it is counted at.
        Instant now = clock.instant();
        // The border of the clean-up: a count does not depend on whether the clean-up has run since it grew old.
        found.ifPresent(row -> row.startAnewIfLastFailureBefore(now.minus(settings.forgetAfter())));
        if (found.isPresent() && found.get().isPausedAt(now)) {
            return Optional.of(Duration.between(now, found.get().getPausedUntil()));
        }
        FailedAttempt attempt = found.orElseGet(() -> new FailedAttempt(kind, hash));
        attempt.count(now, PauseRule.after(attempt.getFailures() + 1));
        failedAttemptRepository.save(attempt);
        return Optional.empty();
    }

    /** Forgets the attempts for the address: after a success the count starts anew. */
    public void forget(AttemptKind kind, String address) {
        String hash = Sha256.hex(address);
        transaction.executeWithoutResult(status -> failedAttemptRepository.deleteByKindAndSubjectHash(kind, hash));
    }

    /** Removes the rows without failures for the time from the settings: the count for such an address starts anew. */
    @Scheduled(cron = "${ilp.security.failed-attempts.cleanup-cron}")
    public void forgetOld() {
        Instant border = clock.instant().minus(settings.forgetAfter());
        transaction.executeWithoutResult(status -> failedAttemptRepository.deleteOlderThan(border));
    }
}
