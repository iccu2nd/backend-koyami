ALTER TABLE users ADD COLUMN IF NOT EXISTS likes_count bigint NOT NULL DEFAULT 0;
UPDATE users u SET likes_count = l.n FROM (SELECT user_id, count(*) AS n FROM profile_likes GROUP BY user_id) l WHERE l.user_id = u.id;
