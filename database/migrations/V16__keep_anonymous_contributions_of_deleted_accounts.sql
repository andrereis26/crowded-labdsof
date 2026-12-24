-- Deleting an account deletes the participant's data, but what they reported and answered stays
-- without a link to them: the organization still needs it, and nobody can tell who sent it. Core
-- first deletes what could identify them in a report, such as its photo.
--
-- The previous release still writes every user_id. It cannot delete an account, so it meets a row
-- without one only after a rollback (README, rule 4).
ALTER TABLE report
  ALTER COLUMN user_id DROP NOT NULL,
  DROP CONSTRAINT report_user_id_fkey,
  ADD CONSTRAINT report_user_id_fkey
    FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE SET NULL;

ALTER TABLE confirmation
  ALTER COLUMN user_id DROP NOT NULL,
  DROP CONSTRAINT confirmation_user_id_fkey,
  ADD CONSTRAINT confirmation_user_id_fkey
    FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE SET NULL;

ALTER TABLE survey_response
  ALTER COLUMN user_id DROP NOT NULL,
  DROP CONSTRAINT survey_response_user_id_fkey,
  ADD CONSTRAINT survey_response_user_id_fkey
    FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE SET NULL;
