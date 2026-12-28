CREATE TABLE IF NOT EXISTS user_blocks (
  blocker_id integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  blocked_id integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (blocker_id, blocked_id),
  CHECK (blocker_id <> blocked_id)
);
