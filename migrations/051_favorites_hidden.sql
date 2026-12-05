ALTER TABLE users ADD COLUMN IF NOT EXISTS favorites_hidden boolean NOT NULL DEFAULT false;
