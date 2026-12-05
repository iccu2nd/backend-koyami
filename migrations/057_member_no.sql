ALTER TABLE users ADD COLUMN IF NOT EXISTS member_no integer;
CREATE SEQUENCE IF NOT EXISTS users_member_no_seq;
UPDATE users u SET member_no = r.n FROM (SELECT id, row_number() OVER (ORDER BY created_at, id) AS n FROM users) r WHERE u.id = r.id AND u.member_no IS NULL;
SELECT setval('users_member_no_seq', COALESCE((SELECT max(member_no) FROM users), 0) + 1, false);
ALTER TABLE users ALTER COLUMN member_no SET DEFAULT nextval('users_member_no_seq');
CREATE UNIQUE INDEX IF NOT EXISTS users_member_no_idx ON users (member_no);
