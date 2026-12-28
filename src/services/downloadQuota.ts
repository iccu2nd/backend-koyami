import { createHash } from 'node:crypto'
import type { Pool } from 'pg'
import { config } from '../config.js'
import { inTx } from './coins.js'

const WIB = 7 * 3_600_000
type Period = 'day' | 'week' | 'month'

export const periodBounds = (now: number, period: Period) => {
  const w = new Date(now + WIB)
  const y = w.getUTCFullYear(), m = w.getUTCMonth(), d = w.getUTCDate()
  if (period === 'month') return { start: Date.UTC(y, m, 1) - WIB, end: Date.UTC(y, m + 1, 1) - WIB }
  if (period === 'week') {
    const s = Date.UTC(y, m, d - ((w.getUTCDay() + 6) % 7)) - WIB
    return { start: s, end: s + 7 * 86_400_000 }
  }
  const s = Date.UTC(y, m, d) - WIB
  return { start: s, end: s + 86_400_000 }
}

export interface QuotaState { used: number; limit: number | null; resetAt: number; unlimited: boolean; tickets?: number }

const REFUND_CAP = 5
type Q = Pick<Pool, 'query'>

export class DownloadQuotaService {
  constructor(private readonly pool: Pool, private readonly limit = config.downloadQuota.limit, private readonly period = config.downloadQuota.period as Period) {}

  private state(used: number, unlimited: boolean, end: number): QuotaState {
    return { used, limit: unlimited ? null : this.limit, resetAt: end, unlimited }
  }

  private async owner(q: Q, userId: number): Promise<string> {
    const { rows } = await q.query('SELECT google_sub FROM users WHERE id = $1', [userId])
    return createHash('sha256').update(rows[0]?.google_sub ? `g:${rows[0].google_sub}` : `id:${userId}`).digest('hex')
  }

  private async tickets(q: Q, userId: number, lock = false): Promise<number> {
    const { rows } = await q.query(`SELECT dl_tickets FROM users WHERE id = $1${lock ? ' FOR UPDATE' : ''}`, [userId])
    return Number(rows[0]?.dl_tickets ?? 0)
  }

  async get(userId: number, premium: boolean): Promise<QuotaState> {
    const { start, end } = periodBounds(Date.now(), this.period)
    if (premium) return this.state(0, true, end)
    const { rows } = await this.pool.query('SELECT cardinality(refs)::int AS n FROM download_quota WHERE owner = $1 AND period_start = $2', [await this.owner(this.pool, userId), new Date(start)])
    return { ...this.state(rows[0]?.n ?? 0, false, end), tickets: await this.tickets(this.pool, userId) }
  }

  async reserve(userId: number, premium: boolean, refs: string[]): Promise<QuotaState & { allowed: string[]; denied: string[] }> {
    const { start, end } = periodBounds(Date.now(), this.period)
    const unique = [...new Set(refs)]
    if (premium) return { ...this.state(0, true, end), allowed: unique, denied: [] }
    return inTx(this.pool, async c => {
      const owner = await this.owner(c, userId)
      await c.query('INSERT INTO download_quota (owner, period_start) VALUES ($1, $2) ON CONFLICT (owner) DO NOTHING', [owner, new Date(start)])
      const { rows } = await c.query('SELECT period_start, refs, refunds FROM download_quota WHERE owner = $1 FOR UPDATE', [owner])
      const fresh = new Date(rows[0].period_start).getTime() >= start
      const held = new Set<string>(fresh ? rows[0].refs : [])
      const allowed: string[] = [], denied: string[] = []
      let tickets = await this.tickets(c, userId, true)
      const before = tickets
      for (const r of unique) {
        if (held.has(r)) allowed.push(r)
        else if (held.size < this.limit) { held.add(r); allowed.push(r) }
        else if (tickets > 0) { tickets--; held.add(r); allowed.push(r) }
        else denied.push(r)
      }
      await c.query('UPDATE download_quota SET period_start = $2, refs = $3, refunds = $4 WHERE owner = $1', [owner, new Date(start), [...held], fresh ? rows[0].refunds : 0])
      if (tickets !== before) await c.query('UPDATE users SET dl_tickets = $2 WHERE id = $1', [userId, tickets])
      return { ...this.state(held.size, false, end), tickets, allowed, denied }
    })
  }

  async refund(userId: number, premium: boolean, refs: string[]): Promise<QuotaState> {
    const { start, end } = periodBounds(Date.now(), this.period)
    if (premium) return this.state(0, true, end)
    return inTx(this.pool, async c => {
      const owner = await this.owner(c, userId)
      const { rows } = await c.query('SELECT refs, refunds FROM download_quota WHERE owner = $1 AND period_start = $2 FOR UPDATE', [owner, new Date(start)])
      if (!rows[0]) return this.state(0, false, end)
      const ask = new Set(refs)
      const drop = (rows[0].refs as string[]).filter(r => ask.has(r)).slice(0, Math.max(0, REFUND_CAP - rows[0].refunds))
      const left = (rows[0].refs as string[]).filter(r => !drop.includes(r))
      if (drop.length) await c.query('UPDATE download_quota SET refs = $2, refunds = refunds + $3 WHERE owner = $1', [owner, left, drop.length])
      const back = Math.max(0, rows[0].refs.length - this.limit) - Math.max(0, left.length - this.limit)
      if (back > 0) await c.query('UPDATE users SET dl_tickets = dl_tickets + $2::int WHERE id = $1', [userId, back])
      return { ...this.state(left.length, false, end), tickets: await this.tickets(c, userId) }
    })
  }
}
