/** Aturan Coins (murni, mudah diuji). Coins didapat dari aktivitas (buka app harian, membaca, streak, juara season), dari owner (panel admin), dan dari giveaway pengguna lain. */

/** Batas saldo (aman untuk angka JS & bigint). */
export const MAX_COINS = 1_000_000_000_000

/** Jenis catatan di buku besar. */
export const COIN_KINDS = ['daily', 'readday', 'chapter', 'streak', 'season', 'purchase', 'admin', 'refund', 'give', 'giveclaim', 'giverefund'] as const
export type CoinKind = (typeof COIN_KINDS)[number]

/** Hadiah Coins per aktivitas. Ubah angka di sini untuk menyetel ekonomi (tiap hadiah tetap hanya sekali per hari WIB / per season). */
export const COIN_REWARDS = {
  /** buka app (sekali per hari WIB) */
  daily: 2,
  /** membaca chapter pertama hari itu (sekali per hari WIB) */
  readday: 4,
  /** tiap chapter yang dibaca (sekali per chapter) */
  chapter: 2,
  /** batas jumlah chapter yang menghasilkan Coins per hari WIB */
  chapterPerDay: 10,
  /** juara season: peringkat 1 / 2 / 3 */
  season: { 1: 300, 2: 200, 3: 100 } as Record<number, number>
} as const

/** Bonus streak membaca, diberikan saat streak mencapai `days` hari (tiap kelipatan 7 hari, dan tiap kelipatan 30 hari yang lebih besar). 0 = tanpa bonus. */
export function streakBonus(days: number): number {
  const d = Math.floor(days)
  if (d <= 0) return 0
  if (d % 30 === 0) return 100
  if (d % 7 === 0) return 25
  return 0
}
