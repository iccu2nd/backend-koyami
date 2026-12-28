CREATE TABLE IF NOT EXISTS favorites (
  user_id    integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  series_id  text        NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, series_id)
);
CREATE INDEX IF NOT EXISTS favorites_series_idx ON favorites (series_id);
