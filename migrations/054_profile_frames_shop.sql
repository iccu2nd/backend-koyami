-- Profile Frame bergambar + animasi (digambar di app: ProfileFrames.kt). Harga bertingkat sesuai kualitas efek:
--   frame_sakura  200  RARE       kelopak berguguran, bunga bergoyang, kilau tipis
--   frame_momiji  350  EPIC       torii berdenyut, awan mengambang, daun momiji berguguran
--   frame_kitsune 600  LEGENDARY  topeng rubah, ekor berayun, rumbai bergoyang, kabut air
--   frame_oni     800  LEGENDARY  api ungu berkobar, mata menyala, permata berdenyut, bara melayang
--   frame_crown   1200 MYTHIC     mahkota emas, pita bersayap, kilau berputar, prisma permata, partikel mengorbit
-- (label RARE/EPIC/... dihitung app dari harga: 150/300/600/1000). Harga bisa diubah owner lewat PUT /admin/shop/items/:id.
-- Aman dijalankan ulang: nama/harga/deskripsi diperbarui, item yang dinonaktifkan owner tidak diaktifkan lagi.
INSERT INTO shop_items (id, kind, name, description, price, payload, sort) VALUES
  ('frame_sakura',  'frame', 'Frame Sakura',  'Bingkai sakura: kelopak berguguran, bunga bergoyang, kilau lembut.',                        200,  '{"id":"sakura"}',  30),
  ('frame_momiji',  'frame', 'Frame Momiji',  'Torii, awan mengambang & daun momiji berguguran dengan cahaya senja.',                       350,  '{"id":"momiji"}',  31),
  ('frame_kitsune', 'frame', 'Frame Kitsune', 'Topeng rubah, ekor berayun, rumbai bergoyang & kabut air bercahaya.',                        600,  '{"id":"kitsune"}', 32),
  ('frame_oni',     'frame', 'Frame Oni',     'Topeng oni bermata menyala, api ungu berkobar, permata berdenyut & bara melayang.',          800,  '{"id":"oni"}',     33),
  ('frame_crown',   'frame', 'Frame Crown',   'Mahkota emas, pita bersayap, kilau berputar, permata prisma & partikel mengorbit.',          1200, '{"id":"crown"}',   34)
ON CONFLICT (id) DO UPDATE SET
  name = EXCLUDED.name, description = EXCLUDED.description, price = EXCLUDED.price,
  payload = EXCLUDED.payload, sort = EXCLUDED.sort;
