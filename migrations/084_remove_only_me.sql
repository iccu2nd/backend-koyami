-- Pilihan "Hanya saya" dihapus: akun lama dipindah ke "hanya teman".
UPDATE users SET profile_visibility = 'friends' WHERE profile_visibility = 'private';
