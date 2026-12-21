--liquibase formatted sql

--changeset samitava:0062-exercise-dependency-one-run
-- A dependency joins two exercises of one run of parsing: both foreign keys take the run, as the link to a supporting
-- material does. A dependency across two runs that already exists stops the migration instead of being kept.
ALTER TABLE core.exercise_dependency ADD COLUMN parsing_run_id bigint;
UPDATE core.exercise_dependency d
   SET parsing_run_id = e.parsing_run_id
  FROM core.exercise e
 WHERE e.id = d.dependent_exercise_id;
ALTER TABLE core.exercise_dependency ALTER COLUMN parsing_run_id SET NOT NULL,
    DROP CONSTRAINT fk_exercise_dependency__dependent_exercise,
    DROP CONSTRAINT fk_exercise_dependency__prerequisite_exercise,
    ADD CONSTRAINT fk_exercise_dependency__dependent_exercise FOREIGN KEY (dependent_exercise_id, parsing_run_id)
        REFERENCES core.exercise (id, parsing_run_id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_exercise_dependency__prerequisite_exercise FOREIGN KEY (prerequisite_exercise_id, parsing_run_id)
        REFERENCES core.exercise (id, parsing_run_id) ON DELETE CASCADE;
COMMENT ON COLUMN core.exercise_dependency.parsing_run_id IS 'Run of parsing of both exercises, repeated so that the database refuses a dependency across two runs.';
--rollback ALTER TABLE core.exercise_dependency DROP CONSTRAINT fk_exercise_dependency__dependent_exercise, DROP CONSTRAINT fk_exercise_dependency__prerequisite_exercise, ADD CONSTRAINT fk_exercise_dependency__dependent_exercise FOREIGN KEY (dependent_exercise_id) REFERENCES core.exercise (id) ON DELETE CASCADE, ADD CONSTRAINT fk_exercise_dependency__prerequisite_exercise FOREIGN KEY (prerequisite_exercise_id) REFERENCES core.exercise (id) ON DELETE CASCADE, DROP COLUMN parsing_run_id;
