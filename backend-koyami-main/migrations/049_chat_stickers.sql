ALTER TABLE chat_messages ADD COLUMN IF NOT EXISTS sticker_url text;
ALTER TABLE chat_messages DROP CONSTRAINT IF EXISTS chat_messages_body_check;
ALTER TABLE chat_messages ADD CONSTRAINT chat_messages_body_check CHECK (char_length(body) <= 500);
