-- Coins: mata uang di dalam app, dipakai sebagai alat bayar di Shop.
-- Saldo ada di users.coins; setiap perubahan saldo WAJIB tercatat di coin_transactions (buku besar).
ALTER TABLE users ADD COLUMN IF NOT EXISTS coins bigint NOT NULL DEFAULT 0;
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'users_coins_nonneg') THEN
    ALTER TABLE users ADD CONSTRAINT users_coins_nonneg CHECK (coins >= 0);
  END IF;
END $$;

-- Frame/tema yang dibeli di Shop, format 'frame:<id>' / 'theme:<id>'. Pemilik boleh memakainya walau bukan Premium.
ALTER TABLE users ADD COLUMN IF NOT EXISTS owned_styles text[] NOT NULL DEFAULT '{}';

-- Buku besar: delta (+ masuk / - keluar), saldo sesudahnya, jenis, dan ref.
-- (user_id, kind, ref) unik bila ref ada -> hadiah/pembelian yang sama tidak bisa tercatat dua kali.
CREATE TABLE IF NOT EXISTS coin_transactions (
  id         bigserial   PRIMARY KEY,
  user_id    integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  delta      bigint      NOT NULL CHECK (delta <> 0),
  balance    bigint      NOT NULL CHECK (balance >= 0),
  kind       text        NOT NULL,
  ref        text,
  note       text,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS coin_transactions_user_idx ON coin_transactions (user_id, id DESC);
CREATE UNIQUE INDEX IF NOT EXISTS coin_transactions_ref_idx ON coin_transactions (user_id, kind, ref) WHERE ref IS NOT NULL;

-- Katalog Shop. Harga selalu dari sini (server), bukan dari app.
--   premium : payload {"days": N}  -> menambah masa Premium N hari (menumpuk bila masih aktif)
--   frame   : payload {"id": "gold"}  -> membuka frame avatar
--   theme   : payload {"id": "ocean"} -> membuka tema profil
CREATE TABLE IF NOT EXISTS shop_items (
  id          text        PRIMARY KEY CHECK (id ~ '^[a-z0-9_]{2,40}$'),
  kind        text        NOT NULL CHECK (kind IN ('premium', 'frame', 'theme')),
  name        text        NOT NULL CHECK (length(name) BETWEEN 1 AND 60),
  description text        NOT NULL DEFAULT '' CHECK (length(description) <= 200),
  price       bigint      NOT NULL CHECK (price > 0),
  payload     jsonb       NOT NULL DEFAULT '{}',
  active      boolean     NOT NULL DEFAULT true,
  sort        integer     NOT NULL DEFAULT 0,
  created_at  timestamptz NOT NULL DEFAULT now()
);

-- Riwayat pembelian (nama & harga disalin supaya riwayat tetap benar walau katalog berubah).
CREATE TABLE IF NOT EXISTS shop_purchases (
  id         bigserial   PRIMARY KEY,
  user_id    integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  item_id    text        NOT NULL,
  item_name  text        NOT NULL,
  kind       text        NOT NULL,
  price      bigint      NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS shop_purchases_user_idx ON shop_purchases (user_id, id DESC);

-- Isi awal katalog (harga bisa diubah owner lewat /admin/shop/items).
INSERT INTO shop_items (id, kind, name, description, price, payload, sort) VALUES
  ('premium_7d',  'premium', 'Premium 7 Hari',  'Bonus XP 1,5x, tema & frame profil, foto profil GIF.', 150, '{"days":7}',  10),
  ('premium_30d', 'premium', 'Premium 30 Hari', 'Hemat dibanding paket 7 hari.',                         500, '{"days":30}', 20),
  ('frame_gold',    'frame', 'Frame Gold',    'Bingkai avatar emas.',     300, '{"id":"gold"}',    30),
  ('frame_neon',    'frame', 'Frame Neon',    'Bingkai avatar neon.',     300, '{"id":"neon"}',    31),
  ('frame_sakura',  'frame', 'Frame Sakura',  'Bingkai avatar sakura.',   300, '{"id":"sakura"}',  32),
  ('frame_flame',   'frame', 'Frame Flame',   'Bingkai avatar api.',      300, '{"id":"flame"}',   33),
  ('frame_ice',     'frame', 'Frame Ice',     'Bingkai avatar es.',       300, '{"id":"ice"}',     34),
  ('frame_emerald', 'frame', 'Frame Emerald', 'Bingkai avatar zamrud.',   300, '{"id":"emerald"}', 35),
  ('theme_ocean',   'theme', 'Tema Ocean',    'Tema profil biru laut.',   300, '{"id":"ocean"}',   40),
  ('theme_sakura',  'theme', 'Tema Sakura',   'Tema profil sakura.',      300, '{"id":"sakura"}',  41),
  ('theme_aurora',  'theme', 'Tema Aurora',   'Tema profil aurora.',      300, '{"id":"aurora"}',  42),
  ('theme_sunset',  'theme', 'Tema Sunset',   'Tema profil senja.',       300, '{"id":"sunset"}',  43),
  ('theme_gold',    'theme', 'Tema Gold',     'Tema profil emas.',        300, '{"id":"gold"}',    44),
  ('theme_violet',  'theme', 'Tema Violet',   'Tema profil ungu.',        300, '{"id":"violet"}',  45)
ON CONFLICT (id) DO NOTHING;
