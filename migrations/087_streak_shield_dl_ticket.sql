ALTER TABLE users ADD COLUMN IF NOT EXISTS streak_shields integer NOT NULL DEFAULT 0;
ALTER TABLE users ADD COLUMN IF NOT EXISTS dl_tickets integer NOT NULL DEFAULT 0;
ALTER TABLE shop_items DROP CONSTRAINT IF EXISTS shop_items_kind_check;
ALTER TABLE shop_items ADD CONSTRAINT shop_items_kind_check CHECK (kind IN ('premium', 'frame', 'theme', 'card', 'shield', 'ticket'));
INSERT INTO shop_items (id, kind, name, description, price, payload, active, sort) VALUES
  ('streak_shield', 'shield', 'Pelindung Streak', 'Menjaga streak saat kamu bolos 1 hari. Maksimal simpan 2.', 300, '{}', true, 1),
  ('dl_ticket_5', 'ticket', 'Tiket Unduhan', 'Tambahan 5 chapter saat kuota harian habis. Tidak hangus.', 150, '{"chapters":5}', true, 2)
ON CONFLICT (id) DO NOTHING;
