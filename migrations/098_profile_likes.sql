CREATE TABLE IF NOT EXISTS profile_likes (
  user_id    integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  liker_id   integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, liker_id),
  CHECK (user_id <> liker_id)
);
CREATE INDEX IF NOT EXISTS profile_likes_liker_idx ON profile_likes (liker_id);
