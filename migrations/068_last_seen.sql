-- Terakhir terlihat online (diisi saat koneksi WebSocket terakhir pengguna putus); dipakai status Online / "terakhir dilihat" teman.
ALTER TABLE users ADD COLUMN IF NOT EXISTS last_seen_at timestamptz;
