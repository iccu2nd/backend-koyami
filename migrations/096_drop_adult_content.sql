ALTER TABLE users DROP COLUMN IF EXISTS adult_show, DROP COLUMN IF EXISTS adult_confirmed_at;
DELETE FROM schema_migrations WHERE name = '095_adult_content.sql';
