-- When the organization resolved an incident, so a recognition can say how long it took.
-- Nullable, so the previous release, which does not write it, is not affected (README, rule 4).
ALTER TABLE incident ADD COLUMN resolved_at timestamptz;

-- A recognition's impact becomes a code the apps translate, instead of free text. The previous
-- release never writes recognitions, so the check does not affect it.
UPDATE recognition
SET impact = CASE WHEN reached_users > 0 THEN 'ALERT_SENT' ELSE 'HELPFUL' END
WHERE impact NOT IN ('INCIDENT_RESOLVED', 'ALERT_SENT', 'HELPFUL');
ALTER TABLE recognition ADD CONSTRAINT recognition_impact_check
  CHECK (impact IN ('INCIDENT_RESOLVED', 'ALERT_SENT', 'HELPFUL'));
