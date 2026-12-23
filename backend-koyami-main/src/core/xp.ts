
export const XP_RULES = {
  read: { xp: 40, perDay: 1_000_000 },
  comment: { xp: 5, perDay: 10 },
  bookmark: { xp: 3, perDay: 5 },
  daily: { xp: 5, perDay: 1 },
  liked: { xp: 1, perDay: 20 }
} as const
export type XpKind = keyof typeof XP_RULES
export const CLIENT_KINDS = ['read', 'readdone', 'bookmark', 'daily'] as const

export const MAX_LEVEL = 10000

const COST_START = 20
const COST_AT_50 = 300
const COST_RAMP = 1.6
const COST_TAIL = 0.5

export const levelCost = (level: number): number => {
  const l = Math.max(1, Math.floor(level))
  if (l <= 50) return Math.round(COST_START + (COST_AT_50 - COST_START) * Math.pow((l - 1) / 49, COST_RAMP))
  return Math.round(COST_AT_50 * Math.pow(l / 50, COST_TAIL))
}

const CUM: number[] = (() => {
  const a = new Array<number>(MAX_LEVEL + 1).fill(0)
  for (let l = 2; l <= MAX_LEVEL; l++) a[l] = a[l - 1] + levelCost(l - 1)
  return a
})()

export function xpForLevel(level: number): number {
  return CUM[Math.max(1, Math.min(MAX_LEVEL, Math.floor(Number(level) || 1)))]
}

export const XP_MAX = CUM[MAX_LEVEL]

interface LevelInfo {
  level: number
  into: number
  need: number
}

export function levelFor(xp: number): LevelInfo {
  const x = Math.max(0, Math.floor(Number(xp) || 0))
  let lo = 1
  let hi = MAX_LEVEL
  while (lo < hi) {
    const mid = (lo + hi + 1) >> 1
    if (CUM[mid] <= x) lo = mid
    else hi = mid - 1
  }
  const need = levelCost(lo)
  return { level: lo, into: Math.min(x - CUM[lo], lo >= MAX_LEVEL ? need : Infinity), need }
}

const WIB_MS = 7 * 3600_000
const DAY_MS = 86_400_000

const SEASON_EPOCH = Date.UTC(2026, 11, 1)
export const SEASON_DAYS = 60

interface SeasonWindow {
  season: number
  startDay: string
  startAt: number
  endAt: number
}

export function seasonWindow(now = Date.now()): SeasonWindow {
  const today = Math.floor((now + WIB_MS) / DAY_MS) * DAY_MS
  const len = SEASON_DAYS * DAY_MS
  const n = Math.max(0, Math.floor((today - SEASON_EPOCH) / len))
  const start = SEASON_EPOCH + n * len
  return { season: n + 1, startDay: new Date(start).toISOString().slice(0, 10), startAt: start - WIB_MS, endAt: start + len - WIB_MS }
}

export interface Streak {
  current: number
  readToday: boolean
}

export function streakOf(days: readonly string[], now = Date.now()): Streak {
  const toDay = (d: string) => Math.floor(Date.parse(`${d}T00:00:00Z`) / DAY_MS)
  const set = new Set(days.map(toDay).filter(Number.isFinite))
  const today = Math.floor((now + WIB_MS) / DAY_MS)
  const readToday = set.has(today)
  let d = readToday ? today : today - 1
  let current = 0
  while (set.has(d)) { current++; d-- }
  return { current, readToday }
}
