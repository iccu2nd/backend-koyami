-- Kode Premium bisa sekaligus membawa bonus Coins (kode hadiah / paket berbayar).
ALTER TABLE redeem_codes ADD COLUMN IF NOT EXISTS bonus_coins integer NOT NULL DEFAULT 0 CHECK (bonus_coins >= 0);
