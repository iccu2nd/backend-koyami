-- Laporan pengguna dari menu ⋮ di profil: satu laporan per pelapor per pengguna (laporan baru memperbarui alasannya).
CREATE TABLE IF NOT EXISTS user_reports (
  reported_id integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  reporter_id integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  reason      text        NOT NULL DEFAULT 'other',
  created_at  timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (reported_id, reporter_id),
  CHECK (reported_id <> reporter_id)
);
CREATE INDEX IF NOT EXISTS user_reports_created_idx ON user_reports (created_at DESC);
