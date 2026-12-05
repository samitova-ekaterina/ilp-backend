--liquibase formatted sql

--changeset samitava:0053-failed-attempt
-- The count lies in the database, not in the memory of the application: a pause holds after a restart
-- and on every instance of the application.
CREATE TABLE core.failed_attempt (
    id              bigint      GENERATED ALWAYS AS IDENTITY,
    attempt_kind    text        NOT NULL,
    subject_hash    text        NOT NULL,
    failures        integer     NOT NULL,
    paused_until    timestamptz,
    last_failure_at timestamptz NOT NULL,
    CONSTRAINT pk_failed_attempt PRIMARY KEY (id),
    CONSTRAINT uq_failed_attempt__kind_subject UNIQUE (attempt_kind, subject_hash),
    CONSTRAINT ck_failed_attempt__attempt_kind CHECK (attempt_kind IN ('sign_in', 'registration')),
    CONSTRAINT ck_failed_attempt__subject_hash_format CHECK (subject_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_failed_attempt__failures_positive CHECK (failures > 0)
);
-- The hourly clean-up finds the rows without recent failures by this column.
CREATE INDEX ix_failed_attempt__last_failure_at ON core.failed_attempt (last_failure_at);
COMMENT ON TABLE core.failed_attempt IS 'Count of failed attempts in a row for one address: wrong passwords at sign-in or registrations with an address that is taken. Kept also for an address nobody has registered.';
COMMENT ON COLUMN core.failed_attempt.id IS 'Surrogate key.';
COMMENT ON COLUMN core.failed_attempt.attempt_kind IS 'What is counted: sign_in or registration.';
COMMENT ON COLUMN core.failed_attempt.subject_hash IS 'SHA-256 hash of the e-mail address in lower case, as hex. The address itself is not stored: the table also counts attempts for addresses of people who never registered.';
COMMENT ON COLUMN core.failed_attempt.failures IS 'Number of failed attempts in a row.';
COMMENT ON COLUMN core.failed_attempt.paused_until IS 'Moment until which further attempts are refused. NULL while no pause was set.';
COMMENT ON COLUMN core.failed_attempt.last_failure_at IS 'Moment of the last failed attempt. A row without failures for a day is removed.';
--rollback DROP TABLE core.failed_attempt;

--changeset samitava:0053-failed-attempt-privileges
-- Only the application works with the count. The reading role gets nothing: a row tells that someone tried an address.
GRANT SELECT, INSERT, UPDATE, DELETE ON core.failed_attempt TO ilp_write;
--rollback REVOKE ALL ON core.failed_attempt FROM ilp_write;
