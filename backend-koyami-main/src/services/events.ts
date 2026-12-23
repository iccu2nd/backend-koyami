import type { Pool } from 'pg'
import { AppError, ConflictError, NotFoundError, ValidationError } from '../core/errors.js'
import { inTx, postCoins } from './coins.js'

/** Hadiah masih bisa diambil 3 hari setelah event selesai. */
const GRACE = "interval '3 days'"
const DAY_MS = 86_400_000
const WIB_MS = 7 * 3_600_000

export interface NewEvent {
  title: string
  description?: string
  target: number
  days: number
  streakDays?: number
  rewardType: 'premium' | 'coins'
  rewardAmount: number
  maxWinners?: number
}

type Q = Pick<Pool, 'query'>

/** Hari berturut-turut terpanjang dari daftar nomor hari yang urut naik. */
export const longestRun = (days: number[]): number => {
  let best = 0
  let run = 0
  days.forEach((d, i) => {
    run = i > 0 && d === days[i - 1]! + 1 ? run + 1 : 1
    best = Math.max(best, run)
  })
  return best
}

const toEvent = (r: Record<string, any>) => ({
  id: Number(r.id),
  title: String(r.title),
  description: String(r.description),
  target: Number(r.target),
  streakDays: Number(r.streak_days),
  rewardType: String(r.reward_type),
  rewardAmount: Number(r.reward_amount),
  maxWinners: Number(r.max_winners),
  winners: Number(r.winners ?? 0),
  startsAt: new Date(r.starts_at).getTime(),
  endsAt: new Date(r.ends_at).getTime()
})

export class EventService {
  constructor(private readonly pool: Pool) {}

  /** Hanya chapter yang benar-benar selesai dibaca (tercatat sebagai Coins chapter) yang dihitung. */
  private async progress(db: Q, userId: number, startsAt: number, endsAt: number) {
    const { rows } = await db.query(
      `SELECT floor(extract(epoch FROM (created_at AT TIME ZONE 'Asia/Jakarta')) / 86400)::int AS d, count(*)::int AS n
         FROM coin_transactions WHERE user_id = $1 AND kind = 'chapter' AND created_at >= $2 AND created_at <= $3
        GROUP BY 1 ORDER BY 1`,
      [userId, new Date(startsAt), new Date(endsAt)]
    )
    return {
      progress: rows.reduce((a: number, r: { n: number }) => a + Number(r.n), 0),
      streak: longestRun(rows.map((r: { d: number }) => Number(r.d)))
    }
  }

  async list(userId: number | null) {
    const { rows } = await this.pool.query(
      `SELECT e.*, (SELECT count(*) FROM event_claims c WHERE c.event_id = e.id) AS winners,
              EXISTS (SELECT 1 FROM event_claims c WHERE c.event_id = e.id AND c.user_id = $1) AS claimed
         FROM events e WHERE e.ends_at + ${GRACE} > now() ORDER BY e.ends_at LIMIT 20`,
      [userId ?? 0]
    )
    return Promise.all(rows.map(async (r: Record<string, any>) => {
      const e = toEvent(r)
      const p = userId ? await this.progress(this.pool, userId, e.startsAt, e.endsAt) : { progress: 0, streak: 0 }
      const claimed = r.claimed === true
      const full = e.maxWinners > 0 && e.winners >= e.maxWinners
      return { ...e, ...p, claimed, claimable: !!userId && !claimed && !full && p.progress >= e.target && p.streak >= e.streakDays }
    }))
  }

  async claim(userId: number, id: number): Promise<{ claimed: true }> {
    return inTx(this.pool, async c => {
      // FOR UPDATE: kuota pemenang tidak bisa terlewati oleh klaim bersamaan.
      const { rows } = await c.query(`SELECT * FROM events WHERE id = $1 AND ends_at + ${GRACE} > now() FOR UPDATE`, [id])
      if (!rows[0]) throw new NotFoundError('Event tidak ditemukan atau sudah berakhir')
      const e = toEvent(rows[0])
      const p = await this.progress(c, userId, e.startsAt, e.endsAt)
      if (p.progress < e.target || p.streak < e.streakDays) throw new ValidationError('Target event belum tercapai')
      const n = await c.query('SELECT count(*)::int AS n FROM event_claims WHERE event_id = $1', [id])
      if (e.maxWinners > 0 && Number(n.rows[0].n) >= e.maxWinners) throw new AppError(410, 'EVENT_FULL', 'Kuota hadiah sudah habis')
      const ins = await c.query('INSERT INTO event_claims (event_id, user_id) VALUES ($1, $2) ON CONFLICT DO NOTHING RETURNING user_id', [id, userId])
      if (!ins.rows.length) throw new ConflictError('Hadiah sudah kamu ambil')
      if (e.rewardType === 'premium') {
        await c.query('UPDATE users SET premium_until = GREATEST(COALESCE(premium_until, now()), now()) + make_interval(days => $2::int) WHERE id = $1', [userId, e.rewardAmount])
      } else {
        await postCoins(c, userId, e.rewardAmount, 'event', `ev:${id}`, `Hadiah event: ${e.title}`)
      }
      return { claimed: true as const }
    })
  }

  async create(p: NewEvent) {
    const title = p.title.trim()
    if (!title) throw new ValidationError('Judul tidak boleh kosong')
    const streak = p.streakDays ?? 0
    if (streak > p.days) throw new ValidationError('Streak tidak boleh lebih dari durasi event')
    if (p.rewardType === 'premium' && p.rewardAmount > 365) throw new ValidationError('Koyami Plus maksimal 365 hari')
    // Berakhir jam 23.59 WIB pada hari terakhir (durasi 1 = sampai malam ini).
    const endsAt = new Date((Math.floor((Date.now() + WIB_MS) / DAY_MS) + p.days) * DAY_MS - WIB_MS - 1000)
    const { rows } = await this.pool.query(
      `INSERT INTO events (title, description, target, streak_days, reward_type, reward_amount, max_winners, ends_at)
       VALUES ($1, $2, $3, $4, $5, $6, $7, $8) RETURNING *`,
      [title, (p.description ?? '').trim(), p.target, streak, p.rewardType, p.rewardAmount, p.maxWinners ?? 0, endsAt]
    )
    return toEvent(rows[0])
  }

  async remove(id: number): Promise<boolean> {
    const r = await this.pool.query('DELETE FROM events WHERE id = $1', [id])
    return (r.rowCount ?? 0) > 0
  }
}
