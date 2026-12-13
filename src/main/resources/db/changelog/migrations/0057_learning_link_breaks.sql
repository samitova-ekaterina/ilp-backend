--liquibase formatted sql

--changeset samitava:0057-learning-link-break
-- A learner who comes back to a teacher goes on with the same learning link; the time away is kept as a break, so the
-- work of the link can be shown without it.
CREATE TABLE core.learning_link_break (
    id               bigint      GENERATED ALWAYS AS IDENTITY,
    learning_link_id bigint      NOT NULL,
    started_at       timestamptz NOT NULL,
    ended_at         timestamptz NOT NULL,
    CONSTRAINT pk_learning_link_break PRIMARY KEY (id),
    CONSTRAINT fk_learning_link_break__learning_link FOREIGN KEY (learning_link_id)
        REFERENCES core.learning_link (id) ON DELETE CASCADE,
    CONSTRAINT ck_learning_link_break__ended_after_started CHECK (ended_at > started_at)
);
CREATE INDEX ix_learning_link_break__learning_link ON core.learning_link_break (learning_link_id);
COMMENT ON TABLE core.learning_link_break IS 'Break of a learning link with a teacher: from the end of the link, when the learner left the last group of the teacher in its language, to the moment the learner joined a group of the teacher again and the link went on.';
COMMENT ON COLUMN core.learning_link_break.id IS 'Surrogate key.';
COMMENT ON COLUMN core.learning_link_break.learning_link_id IS 'The learning link that had the break.';
COMMENT ON COLUMN core.learning_link_break.started_at IS 'The moment the link ended: the learner left the last group of the teacher or was removed from it.';
COMMENT ON COLUMN core.learning_link_break.ended_at IS 'The moment the learner joined a group of the teacher again and the link went on.';
--rollback DROP TABLE core.learning_link_break;

--changeset samitava:0057-learning-link-break-privileges
-- The application writes a break and reads it, nothing more: a break is a part of the history.
GRANT SELECT ON core.learning_link_break TO ilp_read;
GRANT SELECT, INSERT ON core.learning_link_break TO ilp_write;
--rollback REVOKE ALL ON core.learning_link_break FROM ilp_read, ilp_write;

--changeset samitava:0057-answer-outside-breaks-view
-- The rights of the one who asks, not of the owner of the view: reading through it gives no more than the tables do.
CREATE VIEW core.v_answer_outside_breaks WITH (security_invoker = true) AS
SELECT a.id,
       a.task_id,
       a.learning_link_id,
       a.homework_assignment_id,
       a.content,
       a.result,
       a.attempt_number,
       a.response_time_ms,
       a.active_time_ms,
       a.answered_at,
       a.answer_change_count,
       a.answer_rating,
       a.lesson_exercise_id,
       a.error_type_id,
       a.competition_participation_id,
       a.shown_as_exercise_type_id,
       a.audio_location,
       a.reviewed_at
  FROM core.answer a
  JOIN core.learning_link ll ON ll.id = a.learning_link_id
 WHERE (ll.ended_at IS NULL OR a.answered_at < ll.ended_at)
   AND NOT EXISTS (SELECT 1
                     FROM core.learning_link_break b
                    WHERE b.learning_link_id = a.learning_link_id
                      AND a.answered_at >= b.started_at
                      AND a.answered_at < b.ended_at);
COMMENT ON VIEW core.v_answer_outside_breaks IS 'Answers given while their learning link went on: an answer within a break of the link and an answer after the end of a closed link are left out, so a teacher does not see the work done away from the group.';
GRANT SELECT ON core.v_answer_outside_breaks TO ilp_read, ilp_write;
--rollback DROP VIEW core.v_answer_outside_breaks;
