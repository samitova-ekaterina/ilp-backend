--liquibase formatted sql

--changeset samitava:0065-learning-link-id-learner
-- Unique already through id alone; the pair is named so that an issue below can refer to a link together with its
-- learner.
ALTER TABLE core.learning_link ADD CONSTRAINT uq_learning_link__id_learner UNIQUE (id, learner_user_id);
--rollback ALTER TABLE core.learning_link DROP CONSTRAINT uq_learning_link__id_learner;

--changeset samitava:0065-task-issue
-- The server gives a learner one task at a time and remembers the moment: the time of an answer counts from it.
CREATE TABLE core.task_issue (
    id               bigint      GENERATED ALWAYS AS IDENTITY,
    public_code      text        NOT NULL,
    learning_link_id bigint      NOT NULL,
    learner_user_id  bigint      NOT NULL,
    task_id          bigint      NOT NULL,
    issued_at        timestamptz NOT NULL,
    closed_at        timestamptz,
    close_reason     text,
    CONSTRAINT pk_task_issue PRIMARY KEY (id),
    CONSTRAINT uq_task_issue__public_code UNIQUE (public_code),
    -- Both columns together: an issue cannot name a link of another learner.
    CONSTRAINT fk_task_issue__learning_link_learner FOREIGN KEY (learning_link_id, learner_user_id)
        REFERENCES core.learning_link (id, learner_user_id) ON DELETE CASCADE,
    CONSTRAINT fk_task_issue__task FOREIGN KEY (task_id)
        REFERENCES core.task (id) ON DELETE CASCADE,
    CONSTRAINT ck_task_issue__public_code CHECK (public_code ~ '^[2-9A-HJKMNP-Z]{10}$'),
    CONSTRAINT ck_task_issue__close_reason CHECK (close_reason IN ('answered', 'withdrawn')),
    CONSTRAINT ck_task_issue__closed_has_reason CHECK ((closed_at IS NULL) = (close_reason IS NULL)),
    CONSTRAINT ck_task_issue__closed_after_issued CHECK (closed_at >= issued_at)
);
-- By the learner and not by the link: a learner with two links still has one task open.
CREATE UNIQUE INDEX uq_task_issue__one_open ON core.task_issue (learner_user_id) WHERE closed_at IS NULL;
CREATE INDEX ix_task_issue__link_task ON core.task_issue (learning_link_id, task_id);
CREATE INDEX ix_task_issue__task ON core.task_issue (task_id);
COMMENT ON TABLE core.task_issue IS 'Task given to a learner to answer. A learner has at most one open issue; a closed one is kept with the reason.';
COMMENT ON COLUMN core.task_issue.id IS 'Surrogate key.';
COMMENT ON COLUMN core.task_issue.public_code IS 'Short random value that names the issue in addresses and answers of the API instead of id: ten characters from the digits 2-9 and the capital letters except I, L and O. Given by the application when the task is issued.';
COMMENT ON COLUMN core.task_issue.learning_link_id IS 'Learning link the task is answered in.';
COMMENT ON COLUMN core.task_issue.learner_user_id IS 'The learner of the link. Repeated here for the rule of one open issue of a learner.';
COMMENT ON COLUMN core.task_issue.task_id IS 'The issued task.';
COMMENT ON COLUMN core.task_issue.issued_at IS 'The moment the task was issued; the time of the answer counts from it.';
COMMENT ON COLUMN core.task_issue.closed_at IS 'The moment the issue was closed. NULL while it is open.';
COMMENT ON COLUMN core.task_issue.close_reason IS 'Why the issue was closed: answered, or withdrawn when the task could not be answered any more. NULL while it is open.';
COMMENT ON INDEX core.uq_task_issue__one_open IS 'At most one issue of a learner is open; closed ones are kept in any number.';
--rollback DROP TABLE core.task_issue;

--changeset samitava:0065-task-issue-privileges
-- The application opens and closes an issue and never deletes one.
GRANT SELECT ON core.task_issue TO ilp_read;
GRANT SELECT, INSERT, UPDATE ON core.task_issue TO ilp_write;
--rollback REVOKE ALL ON core.task_issue FROM ilp_read, ilp_write;
