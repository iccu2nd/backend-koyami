-- Profil privat: hanya teman yang bisa melihat isi profil.
ALTER TABLE users ADD COLUMN IF NOT EXISTS profile_private boolean NOT NULL DEFAULT false;
