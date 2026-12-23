-- Penghematan jangka panjang (index = 60%+ isi database; chapter adalah tabel dengan baris terbanyak).
--
-- 1) chapters_ref_idx (btree di teks panjang "slug:chapter-slug") hanya dipakai untuk pencarian persis `ref = $1`
--    (findChapter). Indeks hash untuk kunci yang sama ±3x lebih kecil dan cukup untuk operator '='.
-- 2) chapters_series_number_idx tumpang tindih dengan UNIQUE (series_id, ref): daftar chapter satu seri hanya
--    ratusan baris, jadi diurutkan langsung tanpa indeks khusus. Satu entri indeks lebih sedikit untuk SETIAP chapter.
-- 3) series_needs_detail_idx adalah indeks parsial `detail_fetched_at IS NULL`; karena crawler hanya menyimpan metadata,
--    hampir semua baris seri memenuhinya, jadi isinya salinan penuh series_last_seen_idx. needingDetail() hanya dipanggil
--    sebentar-sebentar dengan LIMIT kecil, cukup lewat scan tabel seri.
-- Aman dijalankan ulang, tidak mengubah data. Ruang indeks lama dikembalikan lewat REINDEX otomatis (mode compact).

CREATE INDEX IF NOT EXISTS chapters_ref_hash ON chapters USING hash (ref);
DROP INDEX IF EXISTS chapters_ref_idx;
DROP INDEX IF EXISTS chapters_series_number_idx;
DROP INDEX IF EXISTS series_needs_detail_idx;

-- Tabel yang sering diperbarui diberi ruang kosong 10% supaya update bisa HOT (tanpa menulis ulang indeks) bila kolom ber-indeks tak berubah.
ALTER TABLE series SET (fillfactor = 90);
ALTER TABLE chapters SET (fillfactor = 95);
