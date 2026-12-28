ALTER TABLE users ADD COLUMN IF NOT EXISTS diamonds bigint NOT NULL DEFAULT 0 CHECK (diamonds >= 0);
CREATE TABLE IF NOT EXISTS diamond_transactions (
  id         bigserial   PRIMARY KEY,
  user_id    integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  delta      bigint      NOT NULL CHECK (delta <> 0),
  balance    bigint      NOT NULL CHECK (balance >= 0),
  kind       text        NOT NULL,
  ref        text,
  note       text,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS diamond_transactions_user_idx ON diamond_transactions (user_id, id DESC);
CREATE UNIQUE INDEX IF NOT EXISTS diamond_transactions_ref_idx ON diamond_transactions (user_id, kind, ref) WHERE ref IS NOT NULL;
ALTER TABLE shop_items ADD COLUMN IF NOT EXISTS currency text NOT NULL DEFAULT 'coins' CHECK (currency IN ('coins', 'diamonds'));
ALTER TABLE shop_purchases ADD COLUMN IF NOT EXISTS currency text NOT NULL DEFAULT 'coins';
UPDATE shop_items SET currency = 'diamonds' WHERE id IN ('frame_leopard', 'frame_kelinci', 'frame_mata', 'frame_tangan', 'frame_tengkorak', 'frame_venom');
