ALTER TABLE users ADD COLUMN IF NOT EXISTS streak_free_month text NOT NULL DEFAULT '';
ALTER TABLE users ADD COLUMN IF NOT EXISTS streak_free_used integer NOT NULL DEFAULT 0;
UPDATE shop_items SET description = 'Dipakai setelah jatah gratis 3x per bulan habis. Maksimal simpan 2.' WHERE id = 'streak_shield';
