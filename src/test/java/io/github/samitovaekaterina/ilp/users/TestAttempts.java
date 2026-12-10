package io.github.samitovaekaterina.ilp.users;

import io.github.samitovaekaterina.ilp.users.model.AttemptKind;
import io.github.samitovaekaterina.ilp.users.model.FailedAttempt;
import io.github.samitovaekaterina.ilp.users.repository.FailedAttemptRepository;
import io.github.samitovaekaterina.ilp.users.service.AttemptCounter;
import io.github.samitovaekaterina.ilp.users.service.AttemptSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** The counter of failed attempts on stand-ins held in memory: for fast tests, without a database. */
public final class TestAttempts {

    public static final Duration FORGET_AFTER = Duration.ofHours(24);

    public final List<FailedAttempt> rows = new ArrayList<>();

    /** How many times a row was read under its lock: once by every attempt that is counted or told to wait. */
    public int lockedReads;

    /** Set by a test: a row another request adds at the moment this one adds its first row for the address. */
    public FailedAttempt rowOfAnotherRequest;

    public AttemptCounter counter(Clock clock) {
        return new AttemptCounter(new Rows(), withoutTransactions(), new AttemptSettings(FORGET_AFTER), clock);
    }

    // The stand-ins hold nothing to commit or to roll back, so an operation only has to begin and to end.
    private static PlatformTransactionManager withoutTransactions() {
        return new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {}

            @Override
            public void rollback(TransactionStatus status) {}
        };
    }

    private final class Rows implements FailedAttemptRepository {

        @Override
        public Optional<FailedAttempt> findByKindAndSubjectHash(AttemptKind kind, String subjectHash) {
            lockedReads++;
            return rows.stream()
                    .filter(row -> field(row, "kind") == kind && subjectHash.equals(field(row, "subjectHash")))
                    .findFirst();
        }

        @Override
        public FailedAttempt save(FailedAttempt attempt) {
            boolean alreadyHeld = rows.stream().anyMatch(row -> row == attempt);
            if (!alreadyHeld && rowOfAnotherRequest != null) {
                // What the database does to the second of two rows for one address: it refuses it.
                rows.add(rowOfAnotherRequest);
                rowOfAnotherRequest = null;
                throw new DataIntegrityViolationException("uq_failed_attempt__kind_subject");
            }
            if (!alreadyHeld) {
                rows.add(attempt);
            }
            return attempt;
        }

        @Override
        public int deleteByKindAndSubjectHash(AttemptKind kind, String subjectHash) {
            int before = rows.size();
            rows.removeIf(row -> field(row, "kind") == kind && subjectHash.equals(field(row, "subjectHash")));
            return before - rows.size();
        }

        @Override
        public int deleteOlderThan(Instant moment) {
            int before = rows.size();
            rows.removeIf(row -> ((Instant) field(row, "lastFailureAt")).isBefore(moment));
            return before - rows.size();
        }
    }

    // The class of the table has no getters for these fields: the code of the application does not read them.
    private static Object field(FailedAttempt row, String name) {
        return ReflectionTestUtils.getField(row, name);
    }
}
