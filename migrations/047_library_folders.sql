CREATE TABLE IF NOT EXISTS library_folders (
  user_id    integer NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  id         text    NOT NULL,
  name       text    NOT NULL,
  created_at bigint  NOT NULL DEFAULT 0,
  PRIMARY KEY (user_id, id)
);
CREATE UNIQUE INDEX IF NOT EXISTS library_folders_name_idx ON library_folders (user_id, lower(name));
ALTER TABLE user_library ADD COLUMN IF NOT EXISTS folder text;
