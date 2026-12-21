--liquibase formatted sql

--changeset samitava:0058-parsing-run-outcome-failed
-- A run that broke after the material was accepted gets its own outcome: timed_out would tell the author a wrong cause.
ALTER TABLE core.parsing_run DROP CONSTRAINT ck_parsing_run__outcome,
    ADD CONSTRAINT ck_parsing_run__outcome CHECK (outcome IN ('completed', 'timed_out', 'text_not_extracted', 'failed'));
COMMENT ON COLUMN core.parsing_run.outcome IS 'Outcome: completed, timed_out, text_not_extracted or failed (the run broke on an error after the material was accepted). NULL while running. The application does not write text_not_extracted now: a file without text is refused at upload.';
COMMENT ON COLUMN core.material.processing_status IS 'Processing status: processing, parsed, text_not_extracted or not_parsed. The application does not write text_not_extracted now: a file without text is refused at upload.';
--rollback ALTER TABLE core.parsing_run DROP CONSTRAINT ck_parsing_run__outcome, ADD CONSTRAINT ck_parsing_run__outcome CHECK (outcome IN ('completed', 'timed_out', 'text_not_extracted'));
--rollback COMMENT ON COLUMN core.parsing_run.outcome IS 'Outcome: completed, timed_out or text_not_extracted. NULL while running.';
--rollback COMMENT ON COLUMN core.material.processing_status IS 'Processing status: processing, parsed, text_not_extracted or not_parsed.';

--changeset samitava:0058-parsing-run-one-open
-- The database, not the memory of one instance of the application, keeps a material from being parsed twice at once.
CREATE UNIQUE INDEX uq_parsing_run__open ON core.parsing_run (material_id) WHERE outcome IS NULL;
COMMENT ON INDEX core.uq_parsing_run__open IS 'At most one run of a material has no outcome yet; finished runs are kept in any number.';
--rollback DROP INDEX core.uq_parsing_run__open;

--changeset samitava:0058-parsing-run-pages-without-text
ALTER TABLE core.parsing_run ADD COLUMN pages_without_text integer[];
UPDATE core.parsing_run SET pages_without_text = '{}' WHERE outcome = 'completed';
-- IS NOT DISTINCT FROM: with = a running run (outcome NULL) would make the condition unknown, and a list would pass.
ALTER TABLE core.parsing_run ADD CONSTRAINT ck_parsing_run__pages_without_text_when_completed
    CHECK ((pages_without_text IS NOT NULL) = (outcome IS NOT DISTINCT FROM 'completed'));
-- An empty element passes 0 < ALL, so it is refused on its own.
ALTER TABLE core.parsing_run ADD CONSTRAINT ck_parsing_run__pages_without_text_positive
    CHECK (0 < ALL (pages_without_text) AND array_position(pages_without_text, NULL) IS NULL);
COMMENT ON COLUMN core.parsing_run.pages_without_text IS 'Numbers of the pages of the file where no text was found; they were not parsed and the report names them. An empty list when every page has text. NULL unless the outcome is completed.';
--rollback ALTER TABLE core.parsing_run DROP COLUMN pages_without_text;

--changeset samitava:0058-exercise-title
ALTER TABLE core.exercise ADD COLUMN title text;
ALTER TABLE core.exercise ADD CONSTRAINT ck_exercise__title_not_empty CHECK (title <> '');
COMMENT ON COLUMN core.exercise.title IS 'Title of the exercise as the document gives it, without the number: Gerund or Infinitive? from Exercise 12-Gerund or Infinitive? NULL when the document gives no title.';
--rollback ALTER TABLE core.exercise DROP COLUMN title;

--changeset samitava:0058-public-codes splitStatements:false
-- A material, an exercise and a flag are named outside the server by a short random value: the numbers of rows go
-- in order and would tell how many there are.
ALTER TABLE core.material ADD COLUMN public_code text;
ALTER TABLE core.exercise ADD COLUMN public_code text;
ALTER TABLE core.flag ADD COLUMN public_code text;
-- The rows that exist get their values one by one, in a loop: an UPDATE with a subquery that does not name the row
-- would count the value once and give it to every row.
DO $$
DECLARE
    v_alphabet constant text := '23456789ABCDEFGHJKMNPQRSTUVWXYZ';
    v_table text;
    v_id bigint;
    v_code text;
BEGIN
    FOREACH v_table IN ARRAY ARRAY['material', 'exercise', 'flag'] LOOP
        FOR v_id IN EXECUTE format('SELECT id FROM core.%I', v_table) LOOP
            v_code := '';
            FOR v_position IN 1..10 LOOP
                v_code := v_code || substr(v_alphabet, get_byte(uuid_send(gen_random_uuid()), 0) % 31 + 1, 1);
            END LOOP;
            EXECUTE format('UPDATE core.%I SET public_code = $1 WHERE id = $2', v_table) USING v_code, v_id;
        END LOOP;
    END LOOP;
END
$$;
ALTER TABLE core.material ALTER COLUMN public_code SET NOT NULL;
ALTER TABLE core.exercise ALTER COLUMN public_code SET NOT NULL;
ALTER TABLE core.flag ALTER COLUMN public_code SET NOT NULL;
ALTER TABLE core.material ADD CONSTRAINT uq_material__public_code UNIQUE (public_code);
ALTER TABLE core.exercise ADD CONSTRAINT uq_exercise__public_code UNIQUE (public_code);
ALTER TABLE core.flag ADD CONSTRAINT uq_flag__public_code UNIQUE (public_code);
ALTER TABLE core.material ADD CONSTRAINT ck_material__public_code CHECK (public_code ~ '^[2-9A-HJKMNP-Z]{10}$');
ALTER TABLE core.exercise ADD CONSTRAINT ck_exercise__public_code CHECK (public_code ~ '^[2-9A-HJKMNP-Z]{10}$');
ALTER TABLE core.flag ADD CONSTRAINT ck_flag__public_code CHECK (public_code ~ '^[2-9A-HJKMNP-Z]{10}$');
COMMENT ON COLUMN core.material.public_code IS 'Short random value that names the material in addresses and answers of the API instead of id: ten characters from the digits 2-9 and the capital letters except I, L and O. Given by the application when the material is created.';
COMMENT ON COLUMN core.exercise.public_code IS 'Short random value that names the exercise in addresses and answers of the API instead of id: ten characters from the digits 2-9 and the capital letters except I, L and O. Given by the application when the exercise is created.';
COMMENT ON COLUMN core.flag.public_code IS 'Short random value that names the flag in addresses and answers of the API instead of id: ten characters from the digits 2-9 and the capital letters except I, L and O. Given by the application when the flag is created.';
--rollback ALTER TABLE core.flag DROP COLUMN public_code;
--rollback ALTER TABLE core.exercise DROP COLUMN public_code;
--rollback ALTER TABLE core.material DROP COLUMN public_code;
