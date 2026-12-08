CREATE TABLE IF NOT EXISTS game_matches (
  id         bigserial   PRIMARY KEY,
  p1         integer     REFERENCES users(id) ON DELETE SET NULL,
  p2         integer     REFERENCES users(id) ON DELETE SET NULL,
  stake      bigint      NOT NULL CHECK (stake >= 0),
  status     text        NOT NULL DEFAULT 'active',
  winner     integer,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS game_matches_active_idx ON game_matches (created_at) WHERE status = 'active';
