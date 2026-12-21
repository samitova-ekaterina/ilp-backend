--liquibase formatted sql

--changeset samitava:0060-support-material
-- A text or a recording that several exercises rest on is kept once and linked to each of them.
CREATE TABLE core.support_material (
    id             bigint  GENERATED ALWAYS AS IDENTITY,
    parsing_run_id bigint  NOT NULL,
    kind           text    NOT NULL,
    origin         text    NOT NULL,
    title          text,
    content_text   text,
    address        text,
    source_page    integer,
    CONSTRAINT pk_support_material PRIMARY KEY (id),
    CONSTRAINT fk_support_material__parsing_run FOREIGN KEY (parsing_run_id)
        REFERENCES core.parsing_run (id) ON DELETE CASCADE,
    CONSTRAINT ck_support_material__kind CHECK (kind IN ('text', 'video', 'audio')),
    CONSTRAINT ck_support_material__origin CHECK (origin IN ('document', 'missing', 'author')),
    -- A missing one is known only by the name the instruction gives it.
    CONSTRAINT ck_support_material__missing_has_only_a_title CHECK (
        origin <> 'missing' OR (title IS NOT NULL AND content_text IS NULL AND address IS NULL)),
    CONSTRAINT ck_support_material__text_or_address CHECK (
        origin = 'missing' OR ((content_text IS NOT NULL) = (kind = 'text') AND (address IS NOT NULL) = (kind <> 'text'))),
    CONSTRAINT ck_support_material__page_from_the_document CHECK ((source_page IS NOT NULL) = (origin = 'document')),
    -- The author adds only a link, to a video or an audio, where parsing did not find one.
    CONSTRAINT ck_support_material__author_gives_a_link CHECK (origin <> 'author' OR kind <> 'text'),
    CONSTRAINT ck_support_material__source_page_positive CHECK (source_page > 0),
    CONSTRAINT ck_support_material__texts_not_empty CHECK (title <> '' AND content_text <> '' AND address <> ''),
    CONSTRAINT uq_support_material__id_parsing_run UNIQUE (id, parsing_run_id)
);
CREATE INDEX ix_support_material__parsing_run ON core.support_material (parsing_run_id);
COMMENT ON TABLE core.support_material IS 'Text, video or audio that an exercise rests on, kept once for the run of parsing that found it, however many exercises rest on it.';
COMMENT ON COLUMN core.support_material.id IS 'Surrogate key.';
COMMENT ON COLUMN core.support_material.parsing_run_id IS 'Run of parsing that found the supporting material or flagged it as missing; the material goes away with its runs.';
COMMENT ON COLUMN core.support_material.kind IS 'What the supporting material is: text, video or audio.';
COMMENT ON COLUMN core.support_material.origin IS 'Where it comes from: document (found in the document), missing (the instruction names it, parsing did not find it) or author (the author added a link to a video or an audio).';
COMMENT ON COLUMN core.support_material.title IS 'Name the document or the instruction gives it, for example Stephanie''s Story. Always filled when missing; NULL when it was found by its place right before the exercise and has no name.';
COMMENT ON COLUMN core.support_material.content_text IS 'The text itself, as the document gives it. Filled for the kind text; NULL for video and audio and when missing.';
COMMENT ON COLUMN core.support_material.address IS 'Address of the video or the audio; the file itself is not downloaded. Filled for video and audio; NULL for text and when missing.';
COMMENT ON COLUMN core.support_material.source_page IS 'Page of the document where it was found. NULL when missing or added by the author.';
--rollback DROP TABLE core.support_material;

--changeset samitava:0060-exercise-run-pair
-- The pair the link below refers to, so that an exercise rests only on what the same run of parsing found.
ALTER TABLE core.exercise ADD CONSTRAINT uq_exercise__id_parsing_run UNIQUE (id, parsing_run_id);
--rollback ALTER TABLE core.exercise DROP CONSTRAINT uq_exercise__id_parsing_run;

--changeset samitava:0060-exercise-support-material
-- The run is repeated on purpose: both foreign keys take it, so the two sides belong to one run of parsing.
CREATE TABLE core.exercise_support_material (
    exercise_id         bigint NOT NULL,
    support_material_id bigint NOT NULL,
    parsing_run_id      bigint NOT NULL,
    CONSTRAINT pk_exercise_support_material PRIMARY KEY (exercise_id, support_material_id),
    CONSTRAINT fk_exercise_support_material__exercise FOREIGN KEY (exercise_id, parsing_run_id)
        REFERENCES core.exercise (id, parsing_run_id) ON DELETE CASCADE,
    CONSTRAINT fk_exercise_support_material__support_material FOREIGN KEY (support_material_id, parsing_run_id)
        REFERENCES core.support_material (id, parsing_run_id) ON DELETE CASCADE
);
CREATE INDEX ix_exercise_support_material__support_material ON core.exercise_support_material (support_material_id);
COMMENT ON TABLE core.exercise_support_material IS 'Which exercise rests on which supporting material.';
COMMENT ON COLUMN core.exercise_support_material.exercise_id IS 'The exercise.';
COMMENT ON COLUMN core.exercise_support_material.support_material_id IS 'The supporting material the exercise rests on.';
COMMENT ON COLUMN core.exercise_support_material.parsing_run_id IS 'Run of parsing of both the exercise and the supporting material, repeated so that the database refuses a link across two runs.';
--rollback DROP TABLE core.exercise_support_material;

--changeset samitava:0060-support-material-privileges
-- The application writes what parsing found and what the author added, and removes it with the material.
GRANT SELECT ON core.support_material, core.exercise_support_material TO ilp_read;
GRANT SELECT, INSERT, UPDATE, DELETE ON core.support_material, core.exercise_support_material TO ilp_write;
--rollback REVOKE ALL ON core.support_material, core.exercise_support_material FROM ilp_read, ilp_write;
