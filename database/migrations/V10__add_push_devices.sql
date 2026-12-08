-- Push to the mobile app (ADR 0010). A device is one installation of the app
-- registered for push by its signed-in participant; its token, the Firebase
-- Installation ID that FCM sends to, is unique,
-- so a phone that changes hands moves to the new participant.
CREATE TYPE device_platform AS ENUM ('ANDROID', 'IOS');
CREATE TABLE push_device (
  id uuid PRIMARY KEY,
  user_id uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
  token text NOT NULL UNIQUE,
  platform device_platform NOT NULL,
  registered_at timestamptz NOT NULL
);
CREATE INDEX push_device_user_id_idx ON push_device (user_id);

-- One push of a notification to one device, retried with backoff apart from
-- the message that created the notification. A pending push is due at
-- next_attempt_at; a sent or abandoned one has none.
CREATE TYPE push_delivery_status AS ENUM ('PENDING', 'SENT', 'FAILED');
CREATE TABLE push_delivery (
  id uuid PRIMARY KEY,
  notification_id uuid NOT NULL REFERENCES notification (id) ON DELETE CASCADE,
  device_id uuid NOT NULL REFERENCES push_device (id) ON DELETE CASCADE,
  status push_delivery_status NOT NULL,
  attempts integer NOT NULL CHECK (attempts >= 0),
  next_attempt_at timestamptz,
  sent_at timestamptz,
  UNIQUE (notification_id, device_id)
);
CREATE INDEX push_delivery_device_id_idx ON push_delivery (device_id);
CREATE INDEX push_delivery_due_idx ON push_delivery (next_attempt_at)
  WHERE status = 'PENDING';
