-- Reaksi chat teman menempel di baris pesannya: {"<userId>": "<emoji>"}. Ikut terambil bersama pesan (tanpa query tambahan).
ALTER TABLE direct_messages ADD COLUMN IF NOT EXISTS reactions jsonb NOT NULL DEFAULT '{}'::jsonb;
