-- Stiker komentar: katalog berisi URL saja (tanpa file di server/DB), ditambah admin lewat URL.
-- Komentar menyimpan salinan URL-nya (teks pendek), jadi menghapus stiker dari katalog tidak merusak komentar lama.
CREATE TABLE IF NOT EXISTS stickers (
  id         bigserial   PRIMARY KEY,
  url        text        NOT NULL CHECK (length(url) <= 500),
  created_by integer     REFERENCES users(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS stickers_url_idx ON stickers (url);
ALTER TABLE comments ADD COLUMN IF NOT EXISTS sticker_url text;
