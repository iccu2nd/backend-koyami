-- Paket Premium 3 hari (percobaan murah) & 90 hari (hemat), plus deskripsi manfaat Premium yang baru.
INSERT INTO shop_items (id, kind, name, description, price, payload, sort) VALUES
  ('premium_3d',  'premium', 'Premium 3 Hari',  'Coba dulu: semua manfaat Premium selama 3 hari.', 50,   '{"days":3}',  5),
  ('premium_90d', 'premium', 'Premium 90 Hari', 'Paling hemat dibanding paket lain.',              1200, '{"days":90}', 25)
ON CONFLICT (id) DO NOTHING;

UPDATE shop_items SET description = 'XP 1,5x, Coins 1,5x, diskon Shop 20%, lencana mahkota, tema & frame profil, foto profil GIF.' WHERE id IN ('premium_7d', 'premium_30d');
UPDATE shop_items SET description = 'Semua manfaat Premium: XP & Coins 1,5x, diskon Shop 20%, lencana mahkota, tema & frame profil.' WHERE id IN ('premium_3d', 'premium_90d');
