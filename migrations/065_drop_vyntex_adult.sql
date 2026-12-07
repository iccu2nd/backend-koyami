-- Hapus total jejak provider Vyntex (konten dewasa) + fitur adult_enabled.
-- Termasuk katalog, cache gambar, history baca, library, favorit, dan komentar.

ALTER TABLE users DROP COLUMN IF EXISTS adult_enabled;

-- ---- Katalog inti (FK cascade mengurus series_genres / chapters / series_views) ----
DELETE FROM series WHERE provider = 'vyntex';
DELETE FROM providers WHERE key = 'vyntex';

-- ---- Cache gambar chapter & laporan kesehatan ----
DELETE FROM chapter_images WHERE provider = 'vyntex' OR COALESCE(series_id, '') LIKE 'vyntex:%' OR COALESCE(source, '') = 'vyntex';
DELETE FROM chapter_health WHERE provider = 'vyntex' OR series_provider = 'vyntex';

-- ---- Riwayat baca, library, favorit (series_id = "vyntex:<slug>") ----
DELETE FROM reading_progress WHERE series_id LIKE 'vyntex:%';
DELETE FROM user_library WHERE series_id LIKE 'vyntex:%' OR provider = 'vyntex';
DELETE FROM favorites WHERE series_id LIKE 'vyntex:%';

-- ---- Komentar di halaman seri/chapter Vyntex (target = "s:vyntex:..." / "c:vyntex:...") ----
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
