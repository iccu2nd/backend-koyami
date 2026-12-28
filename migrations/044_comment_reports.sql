-- Laporan komentar dari pengguna. Terhapus otomatis bersama komentarnya, jadi tabel ini tidak menumpuk.
CREATE TABLE IF NOT EXISTS comment_reports (
  comment_id  bigint      NOT NULL REFERENCES comments(id) ON DELETE CASCADE,
  reporter_id integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  created_at  timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (comment_id, reporter_id)
);
