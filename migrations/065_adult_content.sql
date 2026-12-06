-- Komik dewasa (18+): opsi per akun. Hanya berlaku bila akun Premium aktif.
ALTER TABLE users ADD COLUMN IF NOT EXISTS adult_enabled boolean NOT NULL DEFAULT false;
