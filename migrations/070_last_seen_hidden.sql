ALTER TABLE users ADD COLUMN IF NOT EXISTS last_seen_hidden boolean NOT NULL DEFAULT false;
