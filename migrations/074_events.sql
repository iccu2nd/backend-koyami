CREATE TABLE IF NOT EXISTS events (
  id            bigserial   PRIMARY KEY,
  title         text        NOT NULL,
  description   text        NOT NULL DEFAULT '',
  target        integer     NOT NULL CHECK (target > 0),
  streak_days   integer     NOT NULL DEFAULT 0,
  reward_type   text        NOT NULL CHECK (reward_type IN ('premium', 'coins')),
  reward_amount integer     NOT NULL CHECK (reward_amount > 0),
  max_winners   integer     NOT NULL DEFAULT 0,
  starts_at     timestamptz NOT NULL DEFAULT now(),
  ends_at       timestamptz NOT NULL
);

CREATE TABLE IF NOT EXISTS event_claims (
  event_id   bigint      NOT NULL REFERENCES events(id) ON DELETE CASCADE,
  user_id    integer     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  claimed_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (event_id, user_id)
);
