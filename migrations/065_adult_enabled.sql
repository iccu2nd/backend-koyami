-- Pengaturan konten 18+ (Adult): hanya pengguna Premium yang boleh mengaktifkan.
ALTER TABLE users ADD COLUMN IF NOT EXISTS adult_enabled boolean NOT NULL DEFAULT false;
