CREATE TABLE IF NOT EXISTS giveaways (
  id         bigserial   PRIMARY KEY,
  sender_id  integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  total      bigint      NOT NULL CHECK (total > 0),
  winners    integer     NOT NULL CHECK (winners BETWEEN 1 AND 100),
  mode       text        NOT NULL CHECK (mode IN ('equal', 'rank')),
  amounts    bigint[]    NOT NULL,
  claimed    integer     NOT NULL DEFAULT 0,
  status     text        NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'done', 'expired')),
  created_at timestamptz NOT NULL DEFAULT now(),
  expires_at timestamptz NOT NULL
);
CREATE INDEX IF NOT EXISTS giveaways_open_idx ON giveaways (expires_at) WHERE status = 'open';

CREATE TABLE IF NOT EXISTS giveaway_claims (
  giveaway_id bigint      NOT NULL REFERENCES giveaways(id) ON DELETE CASCADE,
  user_id     integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  seq         integer     NOT NULL,
  amount      bigint      NOT NULL,
  created_at  timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (giveaway_id, user_id),
  UNIQUE (giveaway_id, seq)
);

ALTER TABLE chat_messages ADD COLUMN IF NOT EXISTS giveaway_id bigint;
