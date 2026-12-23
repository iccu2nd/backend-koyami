-- Stiker di chat pribadi: sama seperti Global Chat, teks boleh kosong bila ada stiker.
ALTER TABLE direct_messages ADD COLUMN IF NOT EXISTS sticker_url text;
ALTER TABLE direct_messages DROP CONSTRAINT IF EXISTS direct_messages_body_check;
ALTER TABLE direct_messages ADD CONSTRAINT direct_messages_body_check CHECK (char_length(body) <= 500 AND (char_length(body) >= 1 OR sticker_url IS NOT NULL));
