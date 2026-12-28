DROP TABLE IF EXISTS diamond_transactions;
ALTER TABLE users DROP COLUMN IF EXISTS diamonds;
ALTER TABLE shop_items DROP COLUMN IF EXISTS currency;
ALTER TABLE shop_purchases DROP COLUMN IF EXISTS currency;
