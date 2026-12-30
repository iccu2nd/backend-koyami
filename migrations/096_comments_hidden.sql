ALTER TABLE users ADD COLUMN IF NOT EXISTS comments_hidden boolean NOT NULL DEFAULT false;
