-- When the participant last granted or withdrew location consent, so the consent can be shown to
-- have been given (SR-009). Nullable, so the previous release is not affected (README, rule 4).
ALTER TABLE app_user ADD COLUMN location_consent_changed_at timestamptz;

-- Who was asked to confirm each report: one prompt per participant and report, so a top-up never
-- asks the same person twice and only those asked may answer (FR-057, SR-016).
CREATE TABLE confirmation_prompt (
  report_id uuid NOT NULL REFERENCES report (id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
  prompted_at timestamptz NOT NULL,
  PRIMARY KEY (report_id, user_id)
);
CREATE INDEX confirmation_prompt_user_id_idx ON confirmation_prompt (user_id);
