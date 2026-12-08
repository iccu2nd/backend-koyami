/** Aturan XP & kurva level (murni, mudah diuji). */

export const XP_RULES = {
  /** membaca chapter (sekali per chapter, tanpa batas harian) */
  read: { xp: 40, perDay: 1_000_000 },
  /** komentar atau balasan */
  comment: { xp: 5, perDay: 10 },
  /** menambah seri ke pustaka (sekali per seri) */
  bookmark: { xp: 3, perDay: 5 },
  /** membuka aplikasi (sekali per hari) */
  daily: { xp: 5, perDay: 1 },
  /** komentarmu disukai orang lain (sekali per penyuka) */
  liked: { xp: 1, perDay: 20 }
} as const
export type XpKind = keyof typeof XP_RULES
/**
 * Jenis yang boleh dilaporkan app lewat POST /xp/event (komentar & like dihitung server sendiri).
 * `readdone` = app menyatakan chapter benar-benar selesai dibaca (digulir manual, halaman tidak dilompati); hanya memberi Coins chapter, bukan XP.
 */
export const CLIENT_KINDS = ['read', 'readdone', 'bookmark', 'daily'] as const

export const MAX_LEVEL = 10000

/** Biaya naik level: Lv.1→2 = 20 XP, Lv.50→51 = 300 XP, lalu naik pelan (akar kuadrat) supaya level tinggi berat tapi tetap masuk akal. */
const COST_START = 20
const COST_AT_50 = 300
const COST_RAMP = 1.6 // >1: awal landai, makin dekat Lv.50 makin menanjak
const COST_TAIL = 0.5 // setelah Lv.50: biaya ∝ (level/50)^0.5

export const levelCost = (level: number): number => {
  const l = Math.max(1, Math.floor(level))
  if (l <= 50) return Math.round(COST_START + (COST_AT_50 - COST_START) * Math.pow((l - 1) / 49, COST_RAMP))
  return Math.round(COST_AT_50 * Math.pow(l / 50, COST_TAIL))
}

/** CUM[L] = total XP minimum untuk mencapai level L (CUM[1] = 0). Dihitung sekali; semua pencarian level O(log n). */
const CUM: number[] = (() => {
  const a = new Array<number>(MAX_LEVEL + 1).fill(0)
  for (let l = 2; l <= MAX_LEVEL; l++) a[l] = a[l - 1] + levelCost(l - 1)
  return a
})()

/** Total XP minimum untuk mencapai level tertentu (kebalikan [levelFor]); level 1 = 0 XP. */
export function xpForLevel(level: number): number {
  return CUM[Math.max(1, Math.min(MAX_LEVEL, Math.floor(Number(level) || 1)))]
}

/** XP minimum Lv. 10.000 = batas atas XP yang dipakai panel admin. */
export const XP_MAX = CUM[MAX_LEVEL]

interface LevelInfo {
  level: number
  /** XP yang sudah terkumpul di level ini */
  into: number
  /** XP yang dibutuhkan untuk naik dari level ini */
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

/** Season 1 mulai 1 Des 2026 00.00 WIB; tiap season berlangsung SEASON_DAYS hari, lalu langsung season berikutnya. */
const SEASON_EPOCH = Date.UTC(2026, 11, 1)
export const SEASON_DAYS = 60 // ± 2 bulan: cukup lama untuk bersaing, lalu otomatis ganti season

interface SeasonWindow {
  /** Nomor season, mulai dari 1 */
  season: number
  /** Tanggal pertama season (WIB), "YYYY-MM-DD" — cocok dengan kolom xp_events.day */
  startDay: string
  /** Awal season (00.00 WIB), epoch ms */
  startAt: number
  /** Awal season berikutnya = waktu reset papan peringkat, epoch ms */
  endAt: number
}

/** Jendela papan peringkat season: SEASON_DAYS hari sejak 1 Des 2026 00.00 WIB (murni, mudah diuji). */
export function seasonWindow(now = Date.now()): SeasonWindow {
  const today = Math.floor((now + WIB_MS) / DAY_MS) * DAY_MS // "jam dinding" WIB dibaca sebagai UTC
  const len = SEASON_DAYS * DAY_MS
  const n = Math.max(0, Math.floor((today - SEASON_EPOCH) / len))
  const start = SEASON_EPOCH + n * len
  return { season: n + 1, startDay: new Date(start).toISOString().slice(0, 10), startAt: start - WIB_MS, endAt: start + len - WIB_MS }
}

export interface Streak {
  /** jumlah hari berturut-turut membaca; tetap dihitung bila kemarin membaca & hari ini belum (masih bisa diselamatkan) */
  current: number
  /** sudah membaca hari ini (WIB) */
  readToday: boolean
}

/**
 * Streak membaca dari daftar hari (WIB, "YYYY-MM-DD", urutan bebas). Murni, mudah diuji.
 * Hari ini sudah baca -> hitung mundur dari hari ini; belum tapi kemarin baca -> hitung mundur dari kemarin;
 * selain itu streak putus (0).
 */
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
