--liquibase formatted sql

--changeset samitava:0059-body-keys-in-one-style splitStatements:false rollbackSplitStatements:false
-- The keys inside the bodies are written as the fields of the API are, so the screen gets one style in one answer.
-- In a schema of a type a key is named twice: as a key and as a string in a list required, so both are renamed.
CREATE FUNCTION pg_temp.renamed(p_value jsonb, p_names jsonb, p_in_schema boolean, p_key text) RETURNS jsonb
LANGUAGE plpgsql IMMUTABLE AS $$
DECLARE
    v_name text;
BEGIN
    IF jsonb_typeof(p_value) = 'object' THEN
        -- Two keys of one object that would get one name would keep one value: the change stops instead.
        SELECT coalesce(p_names ->> e.key, e.key) INTO v_name
          FROM jsonb_each(p_value) e GROUP BY 1 HAVING count(*) > 1 LIMIT 1;
        IF v_name IS NOT NULL THEN
            RAISE EXCEPTION 'Two keys of one object would get the name %', v_name;
        END IF;
        RETURN coalesce((SELECT jsonb_object_agg(coalesce(p_names ->> e.key, e.key),
                                                 pg_temp.renamed(e.value, p_names, p_in_schema, e.key))
                           FROM jsonb_each(p_value) e), '{}'::jsonb);
    ELSIF jsonb_typeof(p_value) = 'array' THEN
        -- Two names of one list required that would become one leave the schema invalid: the change stops instead.
        IF p_in_schema AND p_key = 'required' THEN
            SELECT coalesce(p_names ->> (a.value #>> '{}'), a.value #>> '{}') INTO v_name
              FROM jsonb_array_elements(p_value) a WHERE jsonb_typeof(a.value) = 'string' GROUP BY 1 HAVING count(*) > 1 LIMIT 1;
            IF v_name IS NOT NULL THEN
                RAISE EXCEPTION 'Two names of one list required would become %', v_name;
            END IF;
        END IF;
        RETURN coalesce((SELECT jsonb_agg(CASE
                                              WHEN p_in_schema AND p_key = 'required' AND jsonb_typeof(a.value) = 'string'
                                                   AND p_names ? (a.value #>> '{}')
                                                  THEN to_jsonb(p_names ->> (a.value #>> '{}'))
                                              ELSE pg_temp.renamed(a.value, p_names, p_in_schema, NULL)
                                          END ORDER BY a.n)
                           FROM jsonb_array_elements(p_value) WITH ORDINALITY a(value, n)), '[]'::jsonb);
    END IF;
    RETURN p_value;
END
$$;
UPDATE core.exercise_type
   SET body_schema = pg_temp.renamed(body_schema, '{"is_example": "isExample", "clue_number": "clueNumber", "given_letters": "givenLetters", "right_items": "rightItems", "selected_position": "selectedPosition"}', true, NULL);
UPDATE core.exercise
   SET shared_body = pg_temp.renamed(shared_body, '{"is_example": "isExample", "clue_number": "clueNumber", "given_letters": "givenLetters", "right_items": "rightItems", "selected_position": "selectedPosition"}', false, NULL)
 WHERE shared_body IS NOT NULL;
UPDATE core.task
   SET body = pg_temp.renamed(body, '{"is_example": "isExample", "clue_number": "clueNumber", "given_letters": "givenLetters", "right_items": "rightItems", "selected_position": "selectedPosition"}', false, NULL);
UPDATE core.answer
   SET content = pg_temp.renamed(content, '{"is_example": "isExample", "clue_number": "clueNumber", "given_letters": "givenLetters", "right_items": "rightItems", "selected_position": "selectedPosition"}', false, NULL);
DROP FUNCTION pg_temp.renamed(jsonb, jsonb, boolean, text);
-- After the renaming no old name is left at any depth: the migration stops and names the column.
DO $check$
DECLARE
    v_old text;
BEGIN
    FOREACH v_old IN ARRAY ARRAY['is_example', 'clue_number', 'given_letters', 'right_items', 'selected_position'] LOOP
        IF EXISTS (SELECT 1 FROM core.exercise_type WHERE jsonb_path_exists(body_schema, ('strict $.**.' || v_old)::jsonpath)) THEN
            RAISE EXCEPTION 'The old key % is left in core.exercise_type.body_schema', v_old;
        END IF;
        IF EXISTS (SELECT 1 FROM core.exercise_type
                    WHERE jsonb_path_exists(body_schema, 'strict $.**.required[*] ? (@ == $old)', jsonb_build_object('old', v_old))) THEN
            RAISE EXCEPTION 'The old key % is left in a list required of core.exercise_type.body_schema', v_old;
        END IF;
        IF EXISTS (SELECT 1 FROM core.exercise WHERE jsonb_path_exists(shared_body, ('strict $.**.' || v_old)::jsonpath)) THEN
            RAISE EXCEPTION 'The old key % is left in core.exercise.shared_body', v_old;
        END IF;
        IF EXISTS (SELECT 1 FROM core.task WHERE jsonb_path_exists(body, ('strict $.**.' || v_old)::jsonpath)) THEN
            RAISE EXCEPTION 'The old key % is left in core.task.body', v_old;
        END IF;
        IF EXISTS (SELECT 1 FROM core.answer WHERE jsonb_path_exists(content, ('strict $.**.' || v_old)::jsonpath)) THEN
            RAISE EXCEPTION 'The old key % is left in core.answer.content', v_old;
        END IF;
    END LOOP;
END
$check$;
--rollback CREATE FUNCTION pg_temp.renamed(p_value jsonb, p_names jsonb, p_in_schema boolean, p_key text) RETURNS jsonb
--rollback LANGUAGE plpgsql IMMUTABLE AS $$
--rollback DECLARE
--rollback     v_name text;
--rollback BEGIN
--rollback     IF jsonb_typeof(p_value) = 'object' THEN
--rollback         SELECT coalesce(p_names ->> e.key, e.key) INTO v_name
--rollback           FROM jsonb_each(p_value) e GROUP BY 1 HAVING count(*) > 1 LIMIT 1;
--rollback         IF v_name IS NOT NULL THEN
--rollback             RAISE EXCEPTION 'Two keys of one object would get the name %', v_name;
--rollback         END IF;
--rollback         RETURN coalesce((SELECT jsonb_object_agg(coalesce(p_names ->> e.key, e.key),
--rollback                                                  pg_temp.renamed(e.value, p_names, p_in_schema, e.key))
--rollback                            FROM jsonb_each(p_value) e), '{}'::jsonb);
--rollback     ELSIF jsonb_typeof(p_value) = 'array' THEN
--rollback         IF p_in_schema AND p_key = 'required' THEN
--rollback             SELECT coalesce(p_names ->> (a.value #>> '{}'), a.value #>> '{}') INTO v_name
--rollback               FROM jsonb_array_elements(p_value) a WHERE jsonb_typeof(a.value) = 'string' GROUP BY 1 HAVING count(*) > 1 LIMIT 1;
--rollback             IF v_name IS NOT NULL THEN
--rollback                 RAISE EXCEPTION 'Two names of one list required would become %', v_name;
--rollback             END IF;
--rollback         END IF;
--rollback         RETURN coalesce((SELECT jsonb_agg(CASE
--rollback                                               WHEN p_in_schema AND p_key = 'required' AND jsonb_typeof(a.value) = 'string'
--rollback                                                    AND p_names ? (a.value #>> '{}')
--rollback                                                   THEN to_jsonb(p_names ->> (a.value #>> '{}'))
--rollback                                               ELSE pg_temp.renamed(a.value, p_names, p_in_schema, NULL)
--rollback                                           END ORDER BY a.n)
--rollback                            FROM jsonb_array_elements(p_value) WITH ORDINALITY a(value, n)), '[]'::jsonb);
--rollback     END IF;
--rollback     RETURN p_value;
--rollback END
--rollback $$;
--rollback UPDATE core.exercise_type SET body_schema = pg_temp.renamed(body_schema, '{"isExample": "is_example", "clueNumber": "clue_number", "givenLetters": "given_letters", "rightItems": "right_items", "selectedPosition": "selected_position"}', true, NULL);
--rollback UPDATE core.exercise SET shared_body = pg_temp.renamed(shared_body, '{"isExample": "is_example", "clueNumber": "clue_number", "givenLetters": "given_letters", "rightItems": "right_items", "selectedPosition": "selected_position"}', false, NULL) WHERE shared_body IS NOT NULL;
--rollback UPDATE core.task SET body = pg_temp.renamed(body, '{"isExample": "is_example", "clueNumber": "clue_number", "givenLetters": "given_letters", "rightItems": "right_items", "selectedPosition": "selected_position"}', false, NULL);
--rollback UPDATE core.answer SET content = pg_temp.renamed(content, '{"isExample": "is_example", "clueNumber": "clue_number", "givenLetters": "given_letters", "rightItems": "right_items", "selectedPosition": "selected_position"}', false, NULL);
--rollback DROP FUNCTION pg_temp.renamed(jsonb, jsonb, boolean, text);

--changeset samitava:0059-flag-reasons-bank-word-and-support
INSERT INTO core.flag_reason (code, name) VALUES
    ('bank_word_repeated', 'Bank word used more than once'),
    ('support_not_found',  'Supporting material not found');
--rollback DELETE FROM core.flag_reason WHERE code IN ('bank_word_repeated', 'support_not_found');

--changeset samitava:0059-display-mode-mark-in-text
ALTER TABLE core.exercise_type DROP CONSTRAINT ck_exercise_type__display_mode,
    ADD CONSTRAINT ck_exercise_type__display_mode CHECK (display_mode IN (
        'choice', 'inline_choice', 'pairs', 'grouping', 'ordering', 'gap_bank', 'image_gap_bank', 'hotspot',
        'gap_bank_typed', 'image_gap_bank_typed', 'grouping_typed', 'choice_typed', 'inline_choice_typed', 'pairs_typed',
        'text_entry', 'image_text_entry', 'replace_marked', 'find_and_correct', 'table_entry', 'crossword',
        'word_search', 'composite', 'extended_text', 'drawing', 'audio_recording', 'mark_in_text'));
--rollback ALTER TABLE core.exercise_type DROP CONSTRAINT ck_exercise_type__display_mode, ADD CONSTRAINT ck_exercise_type__display_mode CHECK (display_mode IN ('choice', 'inline_choice', 'pairs', 'grouping', 'ordering', 'gap_bank', 'image_gap_bank', 'hotspot', 'gap_bank_typed', 'image_gap_bank_typed', 'grouping_typed', 'choice_typed', 'inline_choice_typed', 'pairs_typed', 'text_entry', 'image_text_entry', 'replace_marked', 'find_and_correct', 'table_entry', 'crossword', 'word_search', 'composite', 'extended_text', 'drawing', 'audio_recording'));

--changeset samitava:0059-exercise-types-sentence-transformation-and-mark-in-text
-- A rewritten sentence is typed and checked as a word is, so the type takes the schema of word as it is.
INSERT INTO core.exercise_type (code, name, display_mode, checking_mode, recognition_features, body_schema)
SELECT 'sentence_transformation', 'Sentence transformation', 'text_entry', 'automatic',
       '{"recognizable": true, "instruction_keywords": ["change", "rewrite", "combine", "negative"], "bank": "absent", "layout": "sentences", "key_shape": "sentence_per_item"}'::jsonb,
       body_schema
  FROM core.exercise_type
 WHERE code = 'word';
INSERT INTO core.exercise_type (code, name, display_mode, checking_mode, recognition_features, body_schema) VALUES
    ('mark_in_text', 'Mark words in the text', 'mark_in_text', 'automatic',
        '{"recognizable": true, "instruction_keywords": ["underline", "circle", "identify", "highlight"], "bank": "absent", "layout": "sentences", "key_shape": "marked_fragments"}'::jsonb,
        '{"$schema": "https://json-schema.org/draft/2020-12/schema", "type": "object", "properties": {"body": {"type": "object", "required": ["parts"], "properties": {"parts": {"type": "array", "items": {"type": "object", "required": ["id", "key", "isExample"], "properties": {"id": {"type": "string"}, "key": {"type": "array", "items": {"type": "object", "required": ["position", "length"], "properties": {"position": {"type": "integer", "minimum": 0}, "length": {"type": "integer", "minimum": 1}}}, "minItems": 1}, "isExample": {"type": "boolean"}}}, "minItems": 1}}}, "answer_content": {"type": "object", "required": ["parts"], "properties": {"parts": {"type": "array", "items": {"type": "object", "required": ["id", "marked"], "properties": {"id": {"type": "string"}, "marked": {"type": "array", "items": {"type": "object", "required": ["position", "length"], "properties": {"position": {"type": "integer", "minimum": 0}, "length": {"type": "integer", "minimum": 1}}}}}}}}}}}'::jsonb);
--rollback DELETE FROM core.exercise_type WHERE code IN ('sentence_transformation', 'mark_in_text');

--changeset samitava:0059-recognition-word
-- The words are data by language, not code of the rules: a new language is new rows.
CREATE TABLE core.recognition_word (
    id          bigint GENERATED ALWAYS AS IDENTITY,
    language_id bigint NOT NULL,
    purpose     text   NOT NULL,
    phrase      text   NOT NULL,
    scale_id    bigint,
    CONSTRAINT pk_recognition_word PRIMARY KEY (id),
    CONSTRAINT fk_recognition_word__language FOREIGN KEY (language_id) REFERENCES core.language (id) ON DELETE RESTRICT,
    CONSTRAINT fk_recognition_word__scale FOREIGN KEY (scale_id) REFERENCES core.scale (id) ON DELETE RESTRICT,
    CONSTRAINT ck_recognition_word__purpose CHECK (purpose IN (
        'exercise_start', 'answer_key_start', 'example_word', 'example_phrase', 'alternative_answer',
        'bank_word_repeat', 'exercise_reference', 'picture', 'support_text', 'support_video', 'support_audio',
        'scale_named', 'grammar_construction')),
    CONSTRAINT ck_recognition_word__scale_when_named CHECK ((scale_id IS NOT NULL) = (purpose = 'scale_named')),
    CONSTRAINT ck_recognition_word__phrase_trimmed CHECK (phrase <> '' AND phrase = btrim(phrase))
);
-- The words are searched without letter case, so a word that differs only in case is the same word.
CREATE UNIQUE INDEX uq_recognition_word__phrase ON core.recognition_word (language_id, purpose, lower(phrase));
COMMENT ON TABLE core.recognition_word IS 'Word or phrase by which parsing recognises a place in a document, by the language of the material: the start of an exercise, the answer key, a sample, a picture, a supporting material, a named scale.';
COMMENT ON COLUMN core.recognition_word.id IS 'Surrogate key.';
COMMENT ON COLUMN core.recognition_word.language_id IS 'Language of the material the word is searched in.';
COMMENT ON COLUMN core.recognition_word.purpose IS 'What the word tells: exercise_start, answer_key_start, example_word, example_phrase, alternative_answer, bank_word_repeat, exercise_reference, picture, support_text, support_video, support_audio, scale_named or grammar_construction.';
COMMENT ON COLUMN core.recognition_word.phrase IS 'The word or phrase, searched as a whole word without letter case.';
COMMENT ON COLUMN core.recognition_word.scale_id IS 'Scale the word names. Filled only for scale_named; NULL for the other purposes.';
--rollback DROP TABLE core.recognition_word;

--changeset samitava:0059-recognition-word-privileges
-- The application only reads the words: they change by a migration, as the other reference data do.
GRANT SELECT ON core.recognition_word TO ilp_read, ilp_write;
--rollback REVOKE ALL ON core.recognition_word FROM ilp_read, ilp_write;

--changeset samitava:0059-recognition-words-english
INSERT INTO core.recognition_word (language_id, purpose, phrase)
SELECT l.id, w.purpose, w.phrase
  FROM core.language l
 CROSS JOIN (VALUES
        ('exercise_start', 'Exercise'),
        ('exercise_start', 'EX'),
        ('answer_key_start', 'Answer Key'),
        ('example_word', 'Example'),
        ('example_phrase', 'done for you'),
        ('example_phrase', 'as an example'),
        ('alternative_answer', 'or'),
        ('bank_word_repeat', 'more than once'),
        ('bank_word_repeat', 'more than one time'),
        ('bank_word_repeat', 'can be repeated'),
        ('bank_word_repeat', 'may be repeated'),
        ('exercise_reference', 'Exercise'),
        ('exercise_reference', 'Ex'),
        ('picture', 'picture'),
        ('picture', 'pictures'),
        ('picture', 'photo'),
        ('picture', 'photos'),
        ('picture', 'photograph'),
        ('picture', 'image'),
        ('picture', 'images'),
        ('picture', 'illustration'),
        ('support_text', 'Reading'),
        ('support_text', 'based on'),
        ('support_text', 'Read the passage below'),
        ('support_text', 'Look back at'),
        ('support_video', 'Watch the video'),
        ('support_video', 'Watch this video'),
        ('support_audio', 'Listen to'),
        ('support_audio', 'Follow this link for the listening'),
        ('support_audio', 'Listening Practice'),
        ('support_audio', '(Listening Exercise)')
       ) AS w (purpose, phrase)
 WHERE l.code = 'en';
--rollback DELETE FROM core.recognition_word WHERE language_id = (SELECT id FROM core.language WHERE code = 'en');
