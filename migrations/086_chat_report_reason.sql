ALTER TABLE chat_reports ADD COLUMN IF NOT EXISTS reason text NOT NULL DEFAULT 'other';
