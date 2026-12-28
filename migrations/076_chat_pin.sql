-- Pesan tersemat di Global Chat (satu pesan, hanya owner yang boleh menyematkan).
-- Yang disimpan adalah salinan (isi + nama pengirim), bukan FK: pesan chat dipangkas otomatis (200 terakhir),
-- sedangkan pesan tersemat harus tetap tampil walau aslinya sudah terpangkas/dihapus.
CREATE TABLE IF NOT EXISTS chat_pin (
  id          smallint    PRIMARY KEY DEFAULT 1 CHECK (id = 1),
  message_id  bigint      NOT NULL,
  body        text        NOT NULL DEFAULT '',
  sticker_url text,
  user_id     integer,
  user_name   text        NOT NULL DEFAULT '',
  pinned_by   integer,
  pinned_at   timestamptz NOT NULL DEFAULT now()
);
