--liquibase formatted sql

--changeset samitava:0055-attempt-kinds
-- Two more things are counted by the same rule of pauses: a request for a letter and a wrong current password.
ALTER TABLE core.failed_attempt DROP CONSTRAINT ck_failed_attempt__attempt_kind;
ALTER TABLE core.failed_attempt ADD CONSTRAINT ck_failed_attempt__attempt_kind
    CHECK (attempt_kind IN ('sign_in', 'registration', 'letter_request', 'password_check'));
COMMENT ON TABLE core.failed_attempt IS 'Count of attempts in a row for one address: wrong passwords at sign-in, registrations with an address that is taken, requests for a letter and wrong current passwords in the settings. Kept also for an address nobody has registered.';
COMMENT ON COLUMN core.failed_attempt.attempt_kind IS 'What is counted: sign_in, registration, letter_request or password_check.';
--rollback DELETE FROM core.failed_attempt WHERE attempt_kind IN ('letter_request', 'password_check');
--rollback ALTER TABLE core.failed_attempt DROP CONSTRAINT ck_failed_attempt__attempt_kind;
--rollback ALTER TABLE core.failed_attempt ADD CONSTRAINT ck_failed_attempt__attempt_kind CHECK (attempt_kind IN ('sign_in', 'registration'));
--rollback COMMENT ON TABLE core.failed_attempt IS 'Count of failed attempts in a row for one address: wrong passwords at sign-in or registrations with an address that is taken. Kept also for an address nobody has registered.';
--rollback COMMENT ON COLUMN core.failed_attempt.attempt_kind IS 'What is counted: sign_in or registration.';
