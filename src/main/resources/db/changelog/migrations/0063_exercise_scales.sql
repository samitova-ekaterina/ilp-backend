--liquibase formatted sql

--changeset samitava:0063-exercise-scale
-- An exercise trains several scales, so its scales are rows of a link and no longer one column of the exercise.
CREATE TABLE core.exercise_scale (
    exercise_id bigint NOT NULL,
    scale_id    bigint NOT NULL,
    CONSTRAINT pk_exercise_scale PRIMARY KEY (exercise_id, scale_id),
    CONSTRAINT fk_exercise_scale__exercise FOREIGN KEY (exercise_id)
        REFERENCES core.exercise (id) ON DELETE CASCADE,
    CONSTRAINT fk_exercise_scale__scale FOREIGN KEY (scale_id)
        REFERENCES core.scale (id) ON DELETE RESTRICT
);
COMMENT ON TABLE core.exercise_scale IS 'Scale an exercise trains. An exercise may train several scales; an approved exercise has at least one.';
COMMENT ON COLUMN core.exercise_scale.exercise_id IS 'The exercise.';
COMMENT ON COLUMN core.exercise_scale.scale_id IS 'A scale the exercise trains.';
--rollback DROP TABLE core.exercise_scale;

--changeset samitava:0063-exercise-type-scale
-- The scales a type gives are data: a new type gets its scales with new rows.
CREATE TABLE core.exercise_type_scale (
    exercise_type_id bigint NOT NULL,
    scale_id         bigint NOT NULL,
    CONSTRAINT pk_exercise_type_scale PRIMARY KEY (exercise_type_id, scale_id),
    CONSTRAINT fk_exercise_type_scale__exercise_type FOREIGN KEY (exercise_type_id)
        REFERENCES core.exercise_type (id) ON DELETE RESTRICT,
    CONSTRAINT fk_exercise_type_scale__scale FOREIGN KEY (scale_id)
        REFERENCES core.scale (id) ON DELETE RESTRICT
);
COMMENT ON TABLE core.exercise_type_scale IS 'Scale an exercise of a type trains by the type alone, before its instruction is read. Every type has at least one.';
COMMENT ON COLUMN core.exercise_type_scale.exercise_type_id IS 'The type of exercises.';
COMMENT ON COLUMN core.exercise_type_scale.scale_id IS 'A scale the type gives.';
--rollback DROP TABLE core.exercise_type_scale;

--changeset samitava:0063-exercise-scale-privileges
-- The application writes the scales of an exercise when it is approved; the scales of the types are reference data.
GRANT SELECT ON core.exercise_scale, core.exercise_type_scale TO ilp_read;
GRANT SELECT, INSERT, UPDATE, DELETE ON core.exercise_scale TO ilp_write;
GRANT SELECT ON core.exercise_type_scale TO ilp_write;
--rollback REVOKE ALL ON core.exercise_scale, core.exercise_type_scale FROM ilp_read, ilp_write;

--changeset samitava:0063-exercise-scales-from-the-column
INSERT INTO core.exercise_scale (exercise_id, scale_id)
SELECT id, scale_id FROM core.exercise WHERE scale_id IS NOT NULL;
--rollback DELETE FROM core.exercise_scale;

--changeset samitava:0063-approved-exercise-has-scale-function splitStatements:false
-- A check constraint sees one row, and this rule reads another table, so it is a function called by two triggers.
-- The row of the exercise is locked before it is judged: of two transactions that would break the rule only
-- together, the second waits for the first and then sees what the first has left. It sees that only in a READ
-- COMMITTED transaction: a stricter one keeps the picture of the data it started with, so the function refuses to
-- judge in it. An exercise that is gone, removed together with its scales, is not judged at all.
CREATE FUNCTION core.check_approved_exercise_has_scale() RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    judged_exercise_id bigint;
    judged_status text;
BEGIN
    IF TG_TABLE_NAME = 'exercise' THEN
        judged_exercise_id := NEW.id;
    ELSE
        judged_exercise_id := OLD.exercise_id;
    END IF;
    SELECT status INTO judged_status FROM core.exercise WHERE id = judged_exercise_id FOR NO KEY UPDATE;
    IF FOUND AND current_setting('transaction_isolation') IN ('repeatable read', 'serializable') THEN
        RAISE EXCEPTION 'The scales of an exercise are judged only in a READ COMMITTED transaction: exercise %',
            judged_exercise_id USING ERRCODE = 'feature_not_supported';
    END IF;
    IF judged_status = 'approved'
       AND NOT EXISTS (SELECT 1 FROM core.exercise_scale WHERE exercise_id = judged_exercise_id) THEN
        RAISE EXCEPTION 'An approved exercise must have a scale: exercise %', judged_exercise_id
            USING ERRCODE = 'check_violation', SCHEMA = TG_TABLE_SCHEMA, TABLE = TG_TABLE_NAME, CONSTRAINT = TG_NAME;
    END IF;
    RETURN NULL;
END
$$;
--rollback DROP FUNCTION core.check_approved_exercise_has_scale();

--changeset samitava:0063-approved-exercise-has-scale-triggers
-- Both are put off to the end of the transaction, so the scales and the status may be written in any order.
-- The number of the exercise is watched too: the check remembers the old number and would find nothing under it.
CREATE CONSTRAINT TRIGGER trg_exercise__approved_has_scale
    AFTER INSERT OR UPDATE OF status, id ON core.exercise
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    WHEN (NEW.status = 'approved')
    EXECUTE FUNCTION core.check_approved_exercise_has_scale();
CREATE CONSTRAINT TRIGGER trg_exercise_scale__approved_has_scale
    AFTER DELETE OR UPDATE OF exercise_id ON core.exercise_scale
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION core.check_approved_exercise_has_scale();
COMMENT ON FUNCTION core.check_approved_exercise_has_scale() IS 'Trigger function: refuses a transaction that leaves an approved exercise without a scale in core.exercise_scale. Judges only in a READ COMMITTED transaction.';
COMMENT ON TRIGGER trg_exercise__approved_has_scale ON core.exercise IS 'At the end of the transaction checks an exercise that was added as approved, whose status became approved or that got another number while approved.';
COMMENT ON TRIGGER trg_exercise_scale__approved_has_scale ON core.exercise_scale IS 'At the end of the transaction checks the exercise that lost a scale: its link was removed or moved to another exercise.';
--rollback DROP TRIGGER trg_exercise_scale__approved_has_scale ON core.exercise_scale;
--rollback DROP TRIGGER trg_exercise__approved_has_scale ON core.exercise;

--changeset samitava:0063-exercise-scale-column-removed
-- Only now: until this change set the old check keeps the rule, and from the one above the triggers keep it.
ALTER TABLE core.exercise
    DROP CONSTRAINT ck_exercise__approved_has_scale,
    DROP CONSTRAINT fk_exercise__scale,
    DROP COLUMN scale_id;
--rollback ALTER TABLE core.exercise ADD COLUMN scale_id bigint;
--rollback UPDATE core.exercise e SET scale_id = (SELECT x.scale_id FROM core.exercise_scale x JOIN core.scale s ON s.id = x.scale_id WHERE x.exercise_id = e.id ORDER BY s.display_order LIMIT 1);
--rollback ALTER TABLE core.exercise ADD CONSTRAINT ck_exercise__approved_has_scale CHECK (status <> 'approved' OR scale_id IS NOT NULL), ADD CONSTRAINT fk_exercise__scale FOREIGN KEY (scale_id) REFERENCES core.scale (id) ON DELETE RESTRICT;
--rollback COMMENT ON COLUMN core.exercise.scale_id IS 'Scale the exercise trains. Must be filled before approval.';
