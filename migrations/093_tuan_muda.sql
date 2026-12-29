-- Role "Tuan Muda": diberikan manual oleh owner lewat panel admin.
ALTER TABLE users ADD COLUMN IF NOT EXISTS tuan_muda BOOLEAN NOT NULL DEFAULT false;
