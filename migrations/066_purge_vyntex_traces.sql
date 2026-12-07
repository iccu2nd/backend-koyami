-- Bersihkan sisa jejak Vyntex di data user (history/library/favorit/komentar/cache)
-- Aman dijalankan ulang; untuk DB yang sudah pernah apply 065 versi lama.

DELETE FROM series WHERE provider = 'vyntex';
DELETE FROM providers WHERE key = 'vyntex';

DELETE FROM chapter_images WHERE provider = 'vyntex' OR COALESCE(series_id, '') LIKE 'vyntex:%' OR COALESCE(source, '') = 'vyntex';
DELETE FROM chapter_health WHERE provider = 'vyntex' OR series_provider = 'vyntex';

DELETE FROM reading_progress WHERE series_id LIKE 'vyntex:%';
DELETE FROM user_library WHERE series_id LIKE 'vyntex:%' OR provider = 'vyntex';
DELETE FROM favorites WHERE series_id LIKE 'vyntex:%';

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'comment_votes') THEN
    DELETE FROM comment_votes WHERE comment_id IN (
      SELECT id FROM comments WHERE target LIKE 's:vyntex:%' OR target LIKE 'c:vyntex:%'
    );
  END IF;
  IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'comment_reports') THEN
    DELETE FROM comment_reports WHERE comment_id IN (
      SELECT id FROM comments WHERE target LIKE 's:vyntex:%' OR target LIKE 'c:vyntex:%'
    );
  END IF;
END $$;

DELETE FROM comments WHERE target LIKE 's:vyntex:%' OR target LIKE 'c:vyntex:%';
