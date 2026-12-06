-- Popup di tengah layar saat aplikasi dibuka (berita, info update, event). Dikelola dari Panel Admin.
-- Beda dengan `announcements` (tab Notifikasi › Informasi): popup tampil langsung, gambar & tombol bisa diatur.
CREATE TABLE app_popups (
  id          integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  title       text        NOT NULL,
  body        text        NOT NULL DEFAULT '',
  image_url   text,
  button_text text,
  button_url  text,
  -- true = muncul setiap aplikasi dibuka; false = sekali saja per perangkat (sampai ditutup).
  repeat      boolean     NOT NULL DEFAULT false,
  active      boolean     NOT NULL DEFAULT true,
  created_at  timestamptz NOT NULL DEFAULT now(),
  expires_at  timestamptz
);
CREATE INDEX app_popups_active_idx ON app_popups (created_at DESC) WHERE active;
