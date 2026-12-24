-- Username tidak dipakai lagi: nama tampilan selalu terisi (kolom username tinggal pengenal internal).
CREATE OR REPLACE FUNCTION users_fill_display_name() RETURNS trigger AS $$
BEGIN
  IF COALESCE(btrim(NEW.display_name), '') = '' THEN NEW.display_name := NEW.username; END IF;
  RETURN NEW;
END $$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS users_display_name ON users;
CREATE TRIGGER users_display_name BEFORE INSERT OR UPDATE ON users FOR EACH ROW EXECUTE FUNCTION users_fill_display_name();
UPDATE users SET display_name = username WHERE COALESCE(btrim(display_name), '') = '';
