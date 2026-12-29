ALTER TABLE users ADD COLUMN IF NOT EXISTS adult_show boolean NOT NULL DEFAULT false;
ALTER TABLE users ADD COLUMN IF NOT EXISTS adult_confirmed_at timestamptz;
