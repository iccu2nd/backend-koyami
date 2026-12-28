ALTER TABLE comment_reports ADD COLUMN IF NOT EXISTS reason text NOT NULL DEFAULT 'other';
