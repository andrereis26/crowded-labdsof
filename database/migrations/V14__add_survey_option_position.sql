-- Keeps a survey's options in the order the organization wrote them, and lets Core insert them
-- without an id of its own. The options already stored keep their label order.
ALTER TABLE survey_option ADD COLUMN position integer NOT NULL DEFAULT 0;
ALTER TABLE survey_option ALTER COLUMN id SET DEFAULT gen_random_uuid();

UPDATE survey_option AS o
SET position = ordered.position
FROM (
  SELECT id, row_number() OVER (PARTITION BY event_survey_id ORDER BY label) - 1 AS position
  FROM survey_option
) AS ordered
WHERE o.id = ordered.id;
