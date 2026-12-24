-- Laporan pesan Global Chat dari pengguna. Terhapus otomatis bersama pesannya (pemangkasan chat), jadi tabel ini tidak membengkak.
CREATE TABLE IF NOT EXISTS chat_reports (
  message_id  bigint      NOT NULL REFERENCES chat_messages(id) ON DELETE CASCADE,
  reporter_id integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  created_at  timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (message_id, reporter_id)
);
