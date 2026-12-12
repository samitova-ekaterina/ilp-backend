--liquibase formatted sql

--changeset samitava:0056-public-codes splitStatements:false
-- A group and a learning link are named outside the server by a short random value: the numbers of rows go in order
-- and would tell how many groups and learners there are.
ALTER TABLE core.study_group ADD COLUMN public_code text;
ALTER TABLE core.learning_link ADD COLUMN public_code text;
-- The rows that exist get their values one by one, in a loop: an UPDATE with a subquery that does not name the row
-- would count the value once and give it to every row.
DO $$
DECLARE
    v_alphabet constant text := '23456789ABCDEFGHJKMNPQRSTUVWXYZ';
    v_id bigint;
    v_code text;
BEGIN
    FOR v_id IN SELECT id FROM core.study_group LOOP
        v_code := '';
        FOR v_position IN 1..10 LOOP
            v_code := v_code || substr(v_alphabet, get_byte(uuid_send(gen_random_uuid()), 0) % 31 + 1, 1);
        END LOOP;
        UPDATE core.study_group SET public_code = v_code WHERE id = v_id;
    END LOOP;
    FOR v_id IN SELECT id FROM core.learning_link LOOP
        v_code := '';
        FOR v_position IN 1..10 LOOP
            v_code := v_code || substr(v_alphabet, get_byte(uuid_send(gen_random_uuid()), 0) % 31 + 1, 1);
        END LOOP;
        UPDATE core.learning_link SET public_code = v_code WHERE id = v_id;
    END LOOP;
END
$$;
ALTER TABLE core.study_group ALTER COLUMN public_code SET NOT NULL;
ALTER TABLE core.learning_link ALTER COLUMN public_code SET NOT NULL;
ALTER TABLE core.study_group ADD CONSTRAINT uq_study_group__public_code UNIQUE (public_code);
ALTER TABLE core.learning_link ADD CONSTRAINT uq_learning_link__public_code UNIQUE (public_code);
ALTER TABLE core.study_group ADD CONSTRAINT ck_study_group__public_code
    CHECK (public_code ~ '^[2-9A-HJKMNP-Z]{10}$');
ALTER TABLE core.learning_link ADD CONSTRAINT ck_learning_link__public_code
    CHECK (public_code ~ '^[2-9A-HJKMNP-Z]{10}$');
COMMENT ON COLUMN core.study_group.public_code IS 'Short random value that names the group in addresses and answers of the API instead of id: ten characters from the digits 2-9 and the capital letters except I, L and O. Given by the application when the group is created.';
COMMENT ON COLUMN core.learning_link.public_code IS 'Short random value that names the learning link in addresses and answers of the API instead of id: ten characters from the digits 2-9 and the capital letters except I, L and O. Given by the application when the link is created.';
--rollback ALTER TABLE core.learning_link DROP COLUMN public_code;
--rollback ALTER TABLE core.study_group DROP COLUMN public_code;

--changeset samitava:0056-attempt-kind-invitation-code
-- The codes of invitations a signed-in user sends are counted by the same rule of pauses.
ALTER TABLE core.failed_attempt DROP CONSTRAINT ck_failed_attempt__attempt_kind;
ALTER TABLE core.failed_attempt ADD CONSTRAINT ck_failed_attempt__attempt_kind
    CHECK (attempt_kind IN ('sign_in', 'registration', 'letter_request', 'password_check', 'invitation_code'));
COMMENT ON TABLE core.failed_attempt IS 'Count of attempts in a row for one address: wrong passwords at sign-in, registrations with an address that is taken, requests for a letter, wrong current passwords in the settings and codes of invitations sent by a signed-in user. Kept also for an address nobody has registered.';
COMMENT ON COLUMN core.failed_attempt.attempt_kind IS 'What is counted: sign_in, registration, letter_request, password_check or invitation_code.';
--rollback DELETE FROM core.failed_attempt WHERE attempt_kind = 'invitation_code';
--rollback ALTER TABLE core.failed_attempt DROP CONSTRAINT ck_failed_attempt__attempt_kind;
--rollback ALTER TABLE core.failed_attempt ADD CONSTRAINT ck_failed_attempt__attempt_kind CHECK (attempt_kind IN ('sign_in', 'registration', 'letter_request', 'password_check'));
--rollback COMMENT ON TABLE core.failed_attempt IS 'Count of attempts in a row for one address: wrong passwords at sign-in, registrations with an address that is taken, requests for a letter and wrong current passwords in the settings. Kept also for an address nobody has registered.';
--rollback COMMENT ON COLUMN core.failed_attempt.attempt_kind IS 'What is counted: sign_in, registration, letter_request or password_check.';

--changeset samitava:0056-app-user-learns
-- The role of a learner is kept with the account, as the role of a teacher is: the check of a session reads both
-- from the one row it reads anyway.
ALTER TABLE core.app_user ADD COLUMN learns boolean NOT NULL DEFAULT false;
COMMENT ON COLUMN core.app_user.learns IS 'Whether the user acts as a learner: true from registration for the role learner, or switched on later by joining a group or in the settings. It is not switched off.';
GRANT SELECT (learns) ON core.app_user TO ilp_read;
-- Who registered as a learner, or learns by a learning link, before this column appeared learns already.
UPDATE core.app_user u SET learns = true
 WHERE u.registration_role = 'learner'
    OR EXISTS (SELECT 1 FROM core.learning_link ll WHERE ll.learner_user_id = u.id);
--rollback ALTER TABLE core.app_user DROP COLUMN learns;

--changeset samitava:0056-invitation-one-not-revoked
-- A group has at most one invitation that is not revoked. Whether its time has passed the application checks:
-- now() may not stand in the condition of an index.
CREATE UNIQUE INDEX uq_invitation__not_revoked ON core.invitation (study_group_id) WHERE revoked_at IS NULL;
COMMENT ON INDEX core.uq_invitation__not_revoked IS 'At most one invitation of a group is not revoked; revoked ones are kept in any number.';
COMMENT ON COLUMN core.invitation.code IS 'Code of the invitation, typed by a learner or carried by the link: eight characters from the digits 2-9 and the capital letters except I, L and O, stored without the hyphen it is shown with.';
--rollback COMMENT ON COLUMN core.invitation.code IS 'Random value from which the link address is built.';
--rollback DROP INDEX core.uq_invitation__not_revoked;
