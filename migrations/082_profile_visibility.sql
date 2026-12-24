-- Siapa yang bisa melihat isi profil: public | friends | private (hanya pemilik).
ALTER TABLE users ADD COLUMN IF NOT EXISTS profile_visibility text NOT NULL DEFAULT 'public';
UPDATE users SET profile_visibility = 'friends' WHERE profile_private AND profile_visibility = 'public';
