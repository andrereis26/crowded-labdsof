-- A participant's photo of what they report, at most one, stored by Core without its metadata
-- (ADR 0019). It goes with its report, and so with the reporter's account. A new table, so the
-- previous release is not affected (README, rule 4).
CREATE TABLE report_photo (
  report_id uuid PRIMARY KEY REFERENCES report (id) ON DELETE CASCADE,
  media_type text NOT NULL CHECK (media_type IN ('image/jpeg', 'image/png', 'image/webp')),
  content bytea NOT NULL CHECK (octet_length(content) BETWEEN 1 AND 5242880),
  stored_at timestamptz NOT NULL
);
