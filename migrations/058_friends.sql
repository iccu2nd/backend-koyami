CREATE TABLE IF NOT EXISTS friendships (
  user_a     integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  user_b     integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  requester  integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  accepted   boolean     NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_a, user_b),
  CHECK (user_a < user_b),
  CHECK (requester IN (user_a, user_b))
);
CREATE INDEX IF NOT EXISTS friendships_b_idx ON friendships (user_b);
