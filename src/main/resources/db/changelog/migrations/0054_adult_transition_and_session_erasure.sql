--liquibase formatted sql

--changeset samitava:0054-statistics-consent-question
-- A refusal of a consent is stored nowhere, so without this mark the application could not tell
-- "not asked yet" from "asked and refused".
ALTER TABLE core.app_user ADD COLUMN statistics_consent_question_pending boolean NOT NULL DEFAULT false;
COMMENT ON COLUMN core.app_user.statistics_consent_question_pending IS 'True from the moment the user is moved to the adult group until the user answers the question about the statistics consent anew.';
--rollback ALTER TABLE core.app_user DROP COLUMN statistics_consent_question_pending;

--changeset samitava:0054-erase-personal-data-with-sessions splitStatements:false rollbackSplitStatements:false
-- The rollback is the procedure as it was before, in one piece: Liquibase would cut it at every semicolon otherwise.
-- It has no comments inside: Liquibase removes them when it applies a migration, and the rollback must give the same text.
CREATE OR REPLACE PROCEDURE core.erase_personal_data(p_erasure_request_id bigint)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
AS $$
DECLARE
    v_request core.erasure_request%ROWTYPE;
    v_link core.learning_link%ROWTYPE;
    v_days integer;
BEGIN
    SELECT * INTO v_request FROM core.erasure_request WHERE id = p_erasure_request_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'erase_personal_data: request % does not exist', p_erasure_request_id;
    END IF;
    IF v_request.status <> 'confirmed' THEN
        RAISE EXCEPTION 'erase_personal_data: request % is %, only a confirmed request is executed', p_erasure_request_id, v_request.status;
    END IF;

    IF v_request.scope = 'single_link' THEN
        SELECT * INTO v_link FROM core.learning_link WHERE id = v_request.learning_link_id;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'erase_personal_data: request % has no learning link', p_erasure_request_id;
        END IF;
        IF v_link.link_kind = 'self_directed' THEN
            -- The course exists only for this link; deleting it removes the link with it.
            DELETE FROM core.course WHERE id = v_link.course_id;
        ELSE
            DELETE FROM core.learning_link WHERE id = v_link.id;
        END IF;
    ELSE
        IF v_request.app_user_id IS NULL THEN
            RAISE EXCEPTION 'erase_personal_data: request % has no user', p_erasure_request_id;
        END IF;
        v_days := COALESCE(v_request.material_retention_days, 7);
        -- A link with a teacher may lose the teacher only when it is closed. The learner keeps
        -- working with what was already studied for as long as the materials are kept.
        UPDATE core.learning_link
           SET ended_at = now(),
               access_until = CASE WHEN v_days > 0 THEN (now() AT TIME ZONE 'UTC')::date + v_days END
         WHERE teacher_user_id = v_request.app_user_id AND ended_at IS NULL;
        -- A material other people worked with stays without an owner for the chosen number of days.
        -- "Worked with" means an answer or a revision record of somebody else's learning link.
        IF v_days > 0 THEN
            UPDATE core.material m
               SET owner_user_id = NULL, retained_until = current_date + v_days, folder_id = NULL
             WHERE m.owner_user_id = v_request.app_user_id
               AND EXISTS (
                   SELECT 1
                     FROM core.parsing_run pr
                     JOIN core.exercise e ON e.parsing_run_id = pr.id
                     JOIN core.task t ON t.exercise_id = e.id
                    WHERE pr.material_id = m.id
                      AND (EXISTS (SELECT 1 FROM core.answer a
                                     JOIN core.learning_link ll ON ll.id = a.learning_link_id
                                    WHERE a.task_id = t.id AND ll.learner_user_id <> v_request.app_user_id)
                           OR EXISTS (SELECT 1 FROM core.revision_record rr
                                        JOIN core.learning_link ll ON ll.id = rr.learning_link_id
                                       WHERE rr.task_id = t.id AND ll.learner_user_id <> v_request.app_user_id)));
        END IF;
        -- The other materials go first: their exercises are the main users of the topics of the user.
        DELETE FROM core.material WHERE owner_user_id = v_request.app_user_id;
        -- What still points to a topic of the user keeps existing without the topic.
        UPDATE core.exercise SET topic_id = NULL
         WHERE topic_id IN (SELECT id FROM core.topic WHERE owner_user_id = v_request.app_user_id);
        UPDATE stats.statistics_event SET topic_id = NULL
         WHERE topic_id IN (SELECT id FROM core.topic WHERE owner_user_id = v_request.app_user_id);
        -- Folders from the leaves up: a folder with subfolders cannot be deleted.
        LOOP
            DELETE FROM core.folder f
             WHERE f.owner_user_id = v_request.app_user_id
               AND NOT EXISTS (SELECT 1 FROM core.folder c WHERE c.parent_folder_id = f.id);
            EXIT WHEN NOT FOUND;
        END LOOP;
        -- The sessions are filed under the number of the user: nobody stays signed in as an erased person.
        DELETE FROM core.spring_session WHERE principal_name = v_request.app_user_id::text;
        DELETE FROM core.app_user WHERE id = v_request.app_user_id;
    END IF;

    UPDATE core.erasure_request
       SET status = 'executed', confirmation_code_hash = NULL
     WHERE id = p_erasure_request_id;
END
$$;
--rollback CREATE OR REPLACE PROCEDURE core.erase_personal_data(p_erasure_request_id bigint)
--rollback LANGUAGE plpgsql
--rollback SECURITY DEFINER
--rollback SET search_path = pg_catalog, pg_temp
--rollback AS $$
--rollback DECLARE
--rollback     v_request core.erasure_request%ROWTYPE;
--rollback     v_link core.learning_link%ROWTYPE;
--rollback     v_days integer;
--rollback BEGIN
--rollback     SELECT * INTO v_request FROM core.erasure_request WHERE id = p_erasure_request_id FOR UPDATE;
--rollback     IF NOT FOUND THEN
--rollback         RAISE EXCEPTION 'erase_personal_data: request % does not exist', p_erasure_request_id;
--rollback     END IF;
--rollback     IF v_request.status <> 'confirmed' THEN
--rollback         RAISE EXCEPTION 'erase_personal_data: request % is %, only a confirmed request is executed', p_erasure_request_id, v_request.status;
--rollback     END IF;
--rollback
--rollback     IF v_request.scope = 'single_link' THEN
--rollback         SELECT * INTO v_link FROM core.learning_link WHERE id = v_request.learning_link_id;
--rollback         IF NOT FOUND THEN
--rollback             RAISE EXCEPTION 'erase_personal_data: request % has no learning link', p_erasure_request_id;
--rollback         END IF;
--rollback         IF v_link.link_kind = 'self_directed' THEN
--rollback             DELETE FROM core.course WHERE id = v_link.course_id;
--rollback         ELSE
--rollback             DELETE FROM core.learning_link WHERE id = v_link.id;
--rollback         END IF;
--rollback     ELSE
--rollback         IF v_request.app_user_id IS NULL THEN
--rollback             RAISE EXCEPTION 'erase_personal_data: request % has no user', p_erasure_request_id;
--rollback         END IF;
--rollback         v_days := COALESCE(v_request.material_retention_days, 7);
--rollback         UPDATE core.learning_link
--rollback            SET ended_at = now(),
--rollback                access_until = CASE WHEN v_days > 0 THEN (now() AT TIME ZONE 'UTC')::date + v_days END
--rollback          WHERE teacher_user_id = v_request.app_user_id AND ended_at IS NULL;
--rollback         IF v_days > 0 THEN
--rollback             UPDATE core.material m
--rollback                SET owner_user_id = NULL, retained_until = current_date + v_days, folder_id = NULL
--rollback              WHERE m.owner_user_id = v_request.app_user_id
--rollback                AND EXISTS (
--rollback                    SELECT 1
--rollback                      FROM core.parsing_run pr
--rollback                      JOIN core.exercise e ON e.parsing_run_id = pr.id
--rollback                      JOIN core.task t ON t.exercise_id = e.id
--rollback                     WHERE pr.material_id = m.id
--rollback                       AND (EXISTS (SELECT 1 FROM core.answer a
--rollback                                      JOIN core.learning_link ll ON ll.id = a.learning_link_id
--rollback                                     WHERE a.task_id = t.id AND ll.learner_user_id <> v_request.app_user_id)
--rollback                            OR EXISTS (SELECT 1 FROM core.revision_record rr
--rollback                                         JOIN core.learning_link ll ON ll.id = rr.learning_link_id
--rollback                                        WHERE rr.task_id = t.id AND ll.learner_user_id <> v_request.app_user_id)));
--rollback         END IF;
--rollback         DELETE FROM core.material WHERE owner_user_id = v_request.app_user_id;
--rollback         UPDATE core.exercise SET topic_id = NULL
--rollback          WHERE topic_id IN (SELECT id FROM core.topic WHERE owner_user_id = v_request.app_user_id);
--rollback         UPDATE stats.statistics_event SET topic_id = NULL
--rollback          WHERE topic_id IN (SELECT id FROM core.topic WHERE owner_user_id = v_request.app_user_id);
--rollback         LOOP
--rollback             DELETE FROM core.folder f
--rollback              WHERE f.owner_user_id = v_request.app_user_id
--rollback                AND NOT EXISTS (SELECT 1 FROM core.folder c WHERE c.parent_folder_id = f.id);
--rollback             EXIT WHEN NOT FOUND;
--rollback         END LOOP;
--rollback         DELETE FROM core.app_user WHERE id = v_request.app_user_id;
--rollback     END IF;
--rollback
--rollback     UPDATE core.erasure_request
--rollback        SET status = 'executed', confirmation_code_hash = NULL
--rollback      WHERE id = p_erasure_request_id;
--rollback END
--rollback $$;
