-- Frame bergambar baru (digambar di app: WingsFrame.kt, CoralFrame.kt) dan dua efek kartu profil baru (CardFx.kt).
--   frame_angel  900   LEGENDARY  sayap & halo emas, awan, bulu berguguran, debu emas, kilau bintang
--   frame_coral  800   LEGENDARY  cincin ombak biru, gelembung mengalir, bintang laut & kerang berkilau
--   card_surga   1100  cahaya surga: berkas sinar, awan melayang, bulu jatuh
--   card_laut    1000  dasar laut: berkas cahaya, ikan berenang, rumput laut, gelembung & ombak
-- Aman dijalankan ulang: nama/harga/deskripsi diperbarui, item yang dinonaktifkan owner tidak diaktifkan lagi.
INSERT INTO shop_items (id, kind, name, description, price, payload, sort) VALUES
  ('frame_angel', 'frame', 'Frame Angel', 'Sayap putih, halo emas, awan lembut, bulu berguguran & debu emas bercahaya.',           900,  '{"id":"angel"}',  35),
  ('frame_coral', 'frame', 'Frame Laut',  'Cincin ombak biru, gelembung mengalir, bintang laut & kerang berkilau.',                800,  '{"id":"coral"}',  36),
  ('card_surga',  'card',  'Kartu Surga', 'Berkas cahaya emas, awan melayang & bulu putih berjatuhan pelan.',                      1100, '{"id":"surga"}',  53),
  ('card_laut',   'card',  'Kartu Laut',  'Berkas cahaya air, ikan berenang, rumput laut bergoyang, gelembung & ombak.',           1000, '{"id":"laut"}',   54)
ON CONFLICT (id) DO UPDATE SET
  name = EXCLUDED.name, description = EXCLUDED.description, price = EXCLUDED.price,
  payload = EXCLUDED.payload, sort = EXCLUDED.sort;
