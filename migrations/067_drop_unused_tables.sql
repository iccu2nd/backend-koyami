-- Hapus tabel yang tidak dipakai lagi oleh kode.
-- weekly_winners: digantikan season_winners (045), tidak pernah dibaca lagi.
DROP TABLE IF EXISTS weekly_winners;

-- premium_orders: sistem pembayaran lama sudah dihapus (039). Hanya di-drop bila kosong,
-- supaya riwayat pesanan berbayar yang mungkin tersisa tidak hilang.
DO $$
BEGIN
  IF to_regclass('public.premium_orders') IS NOT NULL THEN
    IF NOT EXISTS (SELECT 1 FROM premium_orders) THEN
      DROP TABLE premium_orders;
    END IF;
  END IF;
END $$;
