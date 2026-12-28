ALTER TABLE direct_messages
  ADD COLUMN IF NOT EXISTS reply_to      bigint,
  ADD COLUMN IF NOT EXISTS reply_sender  integer,
  ADD COLUMN IF NOT EXISTS reply_body    text,
  ADD COLUMN IF NOT EXISTS reply_sticker text;
