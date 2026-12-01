-- Hadiah & pengumuman season.
-- season_participants: tiap pengguna yang ikut season (XP >= batas, atau Top 3), dibekukan saat season berakhir -> lencana "Veteran".
-- Dicatat terpisah karena riwayat XP (xp_events) dipangkas, jadi tak bisa dihitung ulang belakangan.
CREATE TABLE IF NOT EXISTS season_participants (
  season    integer NOT NULL,
  user_id   integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  rank      integer NOT NULL,
  season_xp integer NOT NULL,
  PRIMARY KEY (season, user_id)
);
CREATE INDEX IF NOT EXISTS season_participants_user_idx ON season_participants (user_id);

-- season_notices: penanda satu kali per season untuk push massal ("season dimulai", "segera berakhir"), supaya tidak terkirim dua kali.
CREATE TABLE IF NOT EXISTS season_notices (
  season     integer     NOT NULL,
  kind       text        NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (season, kind)
);
