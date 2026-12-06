export const GIVEAWAY_MODES = ['equal', 'rank'] as const
export type GiveawayMode = (typeof GIVEAWAY_MODES)[number]

export const GIVEAWAY_TTL_MS = 24 * 3_600_000
export const GIVEAWAY_MAX_WINNERS = 100
export const GIVEAWAY_MAX_TOTAL = 1_000_000
export const GIVEAWAY_NOTE_MAX = 100

export interface GiveawayInfo {
  id: number
  total: number
  winners: number
  mode: GiveawayMode
  claimed: number
  /** open = masih bisa diambil, done = habis diambil, expired = lewat 24 jam */
  status: 'open' | 'done' | 'expired'
  expiresAt: number
}

/**
 * Bagian tiap pemenang menurut urutan klaim; jumlahnya selalu tepat `total` dan tiap bagian minimal 1.
 * equal: rata, sisa pembagian ke pengklaim paling awal. rank: bobot turun (n, n-1, ..., 1) di atas jatah dasar 1.
 */
export function splitGiveaway(total: number, winners: number, mode: GiveawayMode): number[] {
  if (mode === 'equal') {
    const base = Math.floor(total / winners)
    const extra = total % winners
    return Array.from({ length: winners }, (_, i) => base + (i < extra ? 1 : 0))
  }
  const rest = total - winners
  const weightSum = (winners * (winners + 1)) / 2
  const out = Array.from({ length: winners }, (_, i) => 1 + Math.floor((rest * (winners - i)) / weightSum))
  let left = total - out.reduce((a, b) => a + b, 0)
  for (let i = 0; left > 0; i = (i + 1) % winners) {
    out[i]++
    left--
  }
  return out
}

export function giveawayInfo(r: Record<string, unknown>, now = Date.now()): GiveawayInfo {
  const expiresAt = new Date(r.expires_at as string).getTime()
  const status = r.status === 'open' && expiresAt <= now ? 'expired' : (r.status as GiveawayInfo['status'])
  return { id: Number(r.id), total: Number(r.total), winners: Number(r.winners), mode: r.mode as GiveawayMode, claimed: Number(r.claimed), status, expiresAt }
}
