-- Juara papan XP season (Top 3), dibekukan saat season berganti (tiap 30 hari, 00.00 WIB) untuk season yang baru selesai.
-- Menggantikan weekly_winners (tabel lama dibiarkan sebagai arsip, tidak dibaca lagi).
CREATE TABLE IF NOT EXISTS season_winners (
  season      integer     NOT NULL,
  season_start date       NOT NULL,
  rank        smallint    NOT NULL CHECK (rank BETWEEN 1 AND 3),
  user_id     integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  season_xp   integer     NOT NULL,
  notified_at timestamptz,
  created_at  timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (season, rank)
);
CREATE INDEX IF NOT EXISTS season_winners_user_idx ON season_winners (user_id, season DESC);
