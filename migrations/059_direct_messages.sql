CREATE TABLE IF NOT EXISTS direct_messages (
  id         bigserial   PRIMARY KEY,
  sender     integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  receiver   integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  body       text        NOT NULL CHECK (length(body) BETWEEN 1 AND 500),
  read       boolean     NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS direct_messages_pair_idx ON direct_messages (LEAST(sender, receiver), GREATEST(sender, receiver), id DESC);
CREATE INDEX IF NOT EXISTS direct_messages_unread_idx ON direct_messages (receiver, sender) WHERE NOT read;
