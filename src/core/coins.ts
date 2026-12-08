/** Aturan Coins (murni, mudah diuji). Coins didapat dari aktivitas (buka app harian, membaca, selesai membaca chapter, streak, juara season), dari owner (panel admin), dan dari giveaway pengguna lain. */

/** Batas saldo (aman untuk angka JS & bigint). */
export const MAX_COINS = 1_000_000_000_000

/** Jenis catatan di buku besar. */
export const COIN_KINDS = ['daily', 'readday', 'chapter', 'streak', 'season', 'purchase', 'admin', 'refund', 'give', 'giveclaim', 'giverefund', 'bet', 'betwin', 'betrefund'] as const
export type CoinKind = (typeof COIN_KINDS)[number]

/** Hadiah Coins per aktivitas. Ubah angka di sini untuk menyetel ekonomi (tiap hadiah tetap hanya sekali per hari WIB / per season). */
export const COIN_REWARDS = {
  /** buka app (sekali per hari WIB) */
  daily: 2,
  /** membaca chapter pertama hari itu (sekali per hari WIB) */
  readday: 4,
  /** tiap chapter yang selesai dibaca: acak min–max (sekali per chapter, TANPA batas harian). Lihat [chapterCoins]. */
  chapter: { min: 3, max: 5 },
  /** juara season: peringkat 1 / 2 / 3 */
  season: { 1: 300, 2: 200, 3: 100 } as Record<number, number>
} as const

/** Jeda minimum (detik) antara app melapor mulai membaca (`read`) dan melapor selesai (`readdone`). Lapor selesai tanpa `read` sebelumnya, atau terlalu cepat, tidak mendapat Coins. */
export const CHAPTER_COIN_MIN_SECS = 12

/** Coins untuk satu chapter yang selesai dibaca: bilangan bulat acak antara COIN_REWARDS.chapter.min dan .max (termasuk keduanya). `rand` bisa diganti saat tes. */
export function chapterCoins(rand: () => number = Math.random): number {
  const { min, max } = COIN_REWARDS.chapter
  return min + Math.min(max - min, Math.floor(rand() * (max - min + 1)))
}

/** Bonus streak membaca, diberikan saat streak mencapai `days` hari (tiap kelipatan 7 hari, dan tiap kelipatan 30 hari yang lebih besar). 0 = tanpa bonus. */
export function streakBonus(days: number): number {
  const d = Math.floor(days)
  if (d <= 0) return 0
  if (d % 30 === 0) return 100
  if (d % 7 === 0) return 25
  return 0
}
