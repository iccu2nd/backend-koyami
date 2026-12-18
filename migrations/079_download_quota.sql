CREATE TABLE IF NOT EXISTS download_quota (
  owner        text        PRIMARY KEY,
  period_start timestamptz NOT NULL,
  refs         text[]      NOT NULL DEFAULT '{}',
  refunds      integer     NOT NULL DEFAULT 0
);
