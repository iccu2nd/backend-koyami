/** Aturan Coins (murni, mudah diuji). Semua angka bisa disetel di sini. */

/** Sumber Coins otomatis. `daily` = buka app (1x/hari), `readday` = baca chapter pertama hari itu (1x/hari). */
export const COIN_RULES = {
  daily: 10,
  readday: 10
} as const
export type CoinEarnKind = keyof typeof COIN_RULES

/** Bonus streak membaca: hari ke-N berturut-turut -> Coins (sekali per rangkaian streak). */
export const STREAK_BONUS: Readonly<Record<number, number>> = { 7: 50, 14: 100, 30: 300, 60: 600, 100: 1000 }

/** Hadiah juara season (peringkat -> Coins). */
export const SEASON_REWARD: Readonly<Record<number, number>> = { 1: 500, 2: 300, 3: 150 }

/** Pengali perolehan Coins untuk Premium (dibulatkan ke atas), sama seperti bonus XP. */
export const PREMIUM_COIN_MULT = 1.5
export const premiumCoins = (base: number): number => Math.ceil(base * PREMIUM_COIN_MULT)

/** Batas saldo (aman untuk angka JS & bigint). */
export const MAX_COINS = 1_000_000_000_000

/** Jenis catatan di buku besar. */
export const COIN_KINDS = ['daily', 'readday', 'streak', 'season', 'purchase', 'admin', 'refund', 'give', 'giveclaim', 'giverefund'] as const
export type CoinKind = (typeof COIN_KINDS)[number]

/** Bonus streak untuk panjang streak tepat `n` (0 bila bukan tonggak). */
export const streakBonusFor = (n: number): number => STREAK_BONUS[n] ?? 0

const DAY_MS = 86_400_000
const WIB_MS = 7 * 3_600_000

/** Tanggal WIB "YYYY-MM-DD" untuk waktu `now`, digeser `daysAgo` hari. */
export const wibDayStr = (now = Date.now(), daysAgo = 0): string => new Date(now + WIB_MS - daysAgo * DAY_MS).toISOString().slice(0, 10)

/** ref unik tonggak streak: `m<N>:<tanggal awal streak>` -> tiap rangkaian streak hanya dapat bonus tonggaknya sekali. */
export const streakRef = (n: number, now = Date.now()): string => `m${n}:${wibDayStr(now, n - 1)}`

/** Jumlah Coins yang masuk (setelah pengali Premium). */
export const earnAmount = (base: number, premium: boolean): number => (premium ? premiumCoins(base) : base)
