CREATE TABLE IF NOT EXISTS chat_reactions (
  message_id bigint  NOT NULL REFERENCES chat_messages(id) ON DELETE CASCADE,
  user_id    integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  emoji      text    NOT NULL,
  PRIMARY KEY (message_id, user_id)
);
ALTER TABLE users ADD COLUMN IF NOT EXISTS hide_pill boolean NOT NULL DEFAULT false;
