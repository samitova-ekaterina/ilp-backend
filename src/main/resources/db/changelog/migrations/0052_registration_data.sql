--liquibase formatted sql

--changeset samitava:0052-app-user-registration-columns
-- What registration and sign-in need to know about a user and the tables did not hold yet.
ALTER TABLE core.app_user ADD COLUMN email_confirmed_at timestamptz;
ALTER TABLE core.app_user ADD COLUMN teaches boolean NOT NULL DEFAULT false;
ALTER TABLE core.app_user ADD COLUMN adult_from date;
-- A teacher sees the answers and mistakes of learners, so only an adult may teach.
ALTER TABLE core.app_user ADD CONSTRAINT ck_app_user__teaches_only_adult
    CHECK (NOT teaches OR age_group = 'adult');
ALTER TABLE core.app_user ADD CONSTRAINT ck_app_user__adult_from_only_minor
    CHECK (adult_from IS NULL OR age_group = '14-17');
-- Only the month is known: a day inside it would look like a date of birth.
ALTER TABLE core.app_user ADD CONSTRAINT ck_app_user__adult_from_first_day
    CHECK (EXTRACT(DAY FROM adult_from) = 1);
COMMENT ON COLUMN core.app_user.email_confirmed_at IS 'Moment the user confirmed the e-mail address by the link from the letter. NULL until it is confirmed.';
COMMENT ON COLUMN core.app_user.teaches IS 'Whether the user acts as a teacher: true from registration for the role teacher, or switched on later in the settings. Only an adult may teach.';
COMMENT ON COLUMN core.app_user.adult_from IS 'Personal data. First day of the month after the 18th birthday: from this day the user is moved to the age group adult and the value is erased. NULL for an adult. The date of birth is not stored.';
-- The reading role sees the columns of a user one by one; the month of coming of age is personal data and stays closed.
GRANT SELECT (email_confirmed_at, teaches) ON core.app_user TO ilp_read;
-- Who registered as a teacher before this column appeared teaches already.
UPDATE core.app_user SET teaches = true WHERE registration_role = 'teacher' AND age_group = 'adult';
--rollback ALTER TABLE core.app_user DROP CONSTRAINT ck_app_user__adult_from_first_day;
--rollback ALTER TABLE core.app_user DROP CONSTRAINT ck_app_user__adult_from_only_minor;
--rollback ALTER TABLE core.app_user DROP CONSTRAINT ck_app_user__teaches_only_adult;
--rollback ALTER TABLE core.app_user DROP COLUMN adult_from;
--rollback ALTER TABLE core.app_user DROP COLUMN teaches;
--rollback ALTER TABLE core.app_user DROP COLUMN email_confirmed_at;

--changeset samitava:0052-one-time-link
CREATE TABLE core.one_time_link (
    id          bigint      GENERATED ALWAYS AS IDENTITY,
    app_user_id bigint      NOT NULL,
    purpose     text        NOT NULL,
    token_hash  text        NOT NULL,
    created_at  timestamptz NOT NULL,
    expires_at  timestamptz NOT NULL,
    used_at     timestamptz,
    CONSTRAINT pk_one_time_link PRIMARY KEY (id),
    CONSTRAINT uq_one_time_link__token_hash UNIQUE (token_hash),
    CONSTRAINT fk_one_time_link__app_user FOREIGN KEY (app_user_id)
        REFERENCES core.app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_one_time_link__purpose CHECK (purpose IN ('email_confirmation', 'password_reset')),
    CONSTRAINT ck_one_time_link__expires_after_created CHECK (expires_at > created_at),
    CONSTRAINT ck_one_time_link__used_after_created CHECK (used_at >= created_at)
);
-- The links of one user are found by this column, for example to cancel the earlier ones when a new letter is sent.
CREATE INDEX ix_one_time_link__app_user ON core.one_time_link (app_user_id);
COMMENT ON TABLE core.one_time_link IS 'Link sent to a user in a letter that works once: to confirm the e-mail address or to set a new password.';
COMMENT ON COLUMN core.one_time_link.id IS 'Surrogate key.';
COMMENT ON COLUMN core.one_time_link.app_user_id IS 'User the letter was sent to.';
COMMENT ON COLUMN core.one_time_link.purpose IS 'What the link is for: email_confirmation or password_reset.';
COMMENT ON COLUMN core.one_time_link.token_hash IS 'Hash of the random value that stands in the link. The value itself is not stored, so a copy of the database opens no link.';
COMMENT ON COLUMN core.one_time_link.created_at IS 'Moment the link was created.';
COMMENT ON COLUMN core.one_time_link.expires_at IS 'Moment after which the link no longer works.';
COMMENT ON COLUMN core.one_time_link.used_at IS 'Moment the link was used. NULL while it is not used.';
--rollback DROP TABLE core.one_time_link;

--changeset samitava:0052-one-time-link-privileges
-- Only the application works with the links. The reading role gets nothing: a link tells who asked for a new password.
GRANT SELECT, INSERT, UPDATE ON core.one_time_link TO ilp_write;
--rollback REVOKE ALL ON core.one_time_link FROM ilp_write;

--changeset samitava:0052-test-adult-from context:test
-- The learner of the age group 14-17 gets the month from which she is an adult.
UPDATE core.app_user SET adult_from = DATE '2028-03-01' WHERE email = 'carla.learner@example.com';
--rollback UPDATE core.app_user SET adult_from = NULL WHERE email = 'carla.learner@example.com';
