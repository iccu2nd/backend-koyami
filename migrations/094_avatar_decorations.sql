-- Koyami: koleksi avatar decoration eksklusif (asset APNG + PNG di Android).
-- Item ini hanya dapat dipasang oleh akun Premium; service shop sudah mengunci pembelian Coins.
INSERT INTO shop_items (id, kind, name, description, price, payload, sort) VALUES
  ('frame_berry_bunny', 'frame', 'Berry Bunny', 'Dekorasi avatar kelinci dan stroberi.', 1200, '{"id":"berry_bunny"}', 60),
  ('frame_cat_ears_noir', 'frame', 'Cat Ears Noir', 'Telinga kucing hitam dengan aksen kumis putih.', 1200, '{"id":"cat_ears_noir"}', 61),
  ('frame_hunny_bunnies', 'frame', 'Hunny Bunnies', 'Dekorasi kelinci bergerak dengan aksen hati dan bintang.', 1200, '{"id":"hunny_bunnies"}', 62),
  ('frame_lone_wolf', 'frame', 'Lone Wolf', 'Dekorasi serigala dengan aksen malam.', 1200, '{"id":"lone_wolf"}', 63),
  ('frame_lunar_wolf', 'frame', 'Lunar Wolf', 'Dekorasi serigala lunar dengan bulan sabit.', 1200, '{"id":"lunar_wolf"}', 64),
  ('frame_neon_cat_hoodie', 'frame', 'Neon Cat Hoodie', 'Hoodie kucing hitam bergaya neon.', 1200, '{"id":"neon_cat_hoodie"}', 65),
  ('frame_pochacco', 'frame', 'Pochacco', 'Dekorasi puppy putih dengan bunga.', 1200, '{"id":"pochacco"}', 66),
  ('frame_ribbon_kitten', 'frame', 'Ribbon Kitten', 'Telinga kucing dengan pita dan lonceng.', 1200, '{"id":"ribbon_kitten"}', 67),
  ('frame_rose_filigree', 'frame', 'Rose Filigree', 'Rangkaian mawar dan sulur dekoratif.', 1200, '{"id":"rose_filigree"}', 68)
ON CONFLICT (id) DO UPDATE SET
  name = EXCLUDED.name, description = EXCLUDED.description, price = EXCLUDED.price,
  payload = EXCLUDED.payload, sort = EXCLUDED.sort;
