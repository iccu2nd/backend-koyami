ALTER TABLE users ADD COLUMN IF NOT EXISTS card text;
ALTER TABLE shop_items DROP CONSTRAINT IF EXISTS shop_items_kind_check;
ALTER TABLE shop_items ADD CONSTRAINT shop_items_kind_check CHECK (kind IN ('premium', 'frame', 'theme', 'card'));
INSERT INTO shop_items (id, kind, name, description, price, payload, sort) VALUES
  ('card_awan',    'card', 'Kartu Langit',  'Awan malam mengalir, bintang berkelip & meteor melintas.',        500,  '{"id":"awan"}',    50),
  ('card_sakura',  'card', 'Kartu Sakura',  'Ranting sakura bergoyang, kelopak berputar & hembusan angin.',    900,  '{"id":"sakura"}',  51),
  ('card_kitsune', 'card', 'Kartu Kitsune', 'Topeng rubah berayun, asap merah & api roh mengelilingi kartu.',  1500, '{"id":"kitsune"}', 52)
ON CONFLICT (id) DO NOTHING;
