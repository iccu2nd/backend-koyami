CREATE TABLE IF NOT EXISTS redeem_codes (
  id            bigserial   PRIMARY KEY,
  code          text        NOT NULL UNIQUE,
  reward_type   text        NOT NULL CHECK (reward_type IN ('premium', 'coins')),
  reward_amount integer     NOT NULL CHECK (reward_amount > 0),
  max_uses      integer     NOT NULL CHECK (max_uses > 0),
  expires_at    timestamptz NOT NULL,
  created_at    timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS redeem_uses (
  code_id bigint      NOT NULL REFERENCES redeem_codes(id) ON DELETE CASCADE,
  user_id integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  used_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (code_id, user_id)
);
