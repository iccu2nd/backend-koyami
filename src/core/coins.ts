
export const MAX_COINS = 1_000_000_000_000

export const COIN_KINDS = ['daily', 'readday', 'chapter', 'streak', 'season', 'purchase', 'admin', 'refund', 'give', 'giveclaim', 'giverefund'] as const
export type CoinKind = (typeof COIN_KINDS)[number]

export const COIN_REWARDS = {
  daily: 2,
  readday: 4,
  chapter: { min: 3, max: 5 },
  // Per hari (WIB): coins penuh sampai Soft, lalu 1 per chapter (Premium 2) sampai Cap. Premium ikut pengali premiumCoins.
  chapterDailySoft: 120,
  chapterDailyCap: 200,
  season: { 1: 300, 2: 200, 3: 100 } as Record<number, number>
} as const

export const CHAPTER_COIN_MIN_SECS = 12

export function chapterCoins(rand: () => number = Math.random): number {
  const { min, max } = COIN_REWARDS.chapter
  return min + Math.min(max - min, Math.floor(rand() * (max - min + 1)))
}

export function streakBonus(days: number): number {
  const d = Math.floor(days)
  if (d <= 0) return 0
  if (d % 30 === 0) return 100
  if (d % 7 === 0) return 25
  return 0
}
