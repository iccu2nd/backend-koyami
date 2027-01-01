import type { Pool } from 'pg'
import { AppError, ConflictError, NotFoundError, ValidationError } from '../core/errors.js'
import { GIVEAWAY_MAX_TOTAL, GIVEAWAY_MAX_WINNERS, GIVEAWAY_MODES, GIVEAWAY_NOTE_MAX, GIVEAWAY_TTL_MS, giveawayInfo, splitGiveaway, type GiveawayInfo, type GiveawayMode } from '../core/giveaway.js'
import { CHAT_KEEP, cleanChat } from './chat.js'
import { inTx, postCoins } from './coins.js'

const SWEEP_EVERY_MS = 30_000
const FINISHED_BEFORE_TODAY = "status <> 'open' AND created_at < date_trunc('day', now() AT TIME ZONE 'Asia/Jakarta') AT TIME ZONE 'Asia/Jakarta'"

export interface GiveawayClaimer {
  userId: number
  name: string
  avatarV: number
  amount: number
  seq: number
}

export interface GiveawayDetail extends GiveawayInfo {
  sender: { id: number; name: string }
  mine: number | null
  claims: GiveawayClaimer[]
}

const sum = (a: number[]): number => a.reduce((x, y) => x + y, 0)

export class GiveawayService {
  private lastSweep = 0

  constructor(private readonly pool: Pool) {}

  async create(userId: number, p: { total: unknown; winners: unknown; mode: unknown; message?: unknown }): Promise<{ messageId: number; balance: number }> {
    const total = Number(p.total)
    const winners = Number(p.winners)
    if (!Number.isInteger(winners) || winners < 1 || winners > GIVEAWAY_MAX_WINNERS) throw new ValidationError(`Jumlah pemenang 1–${GIVEAWAY_MAX_WINNERS}`)
    if (!Number.isInteger(total) || total < winners || total > GIVEAWAY_MAX_TOTAL) throw new ValidationError(`Total Coins minimal ${winners} (1 per pemenang) dan maksimal ${GIVEAWAY_MAX_TOTAL.toLocaleString('id-ID')}`)
    if (!(GIVEAWAY_MODES as readonly unknown[]).includes(p.mode)) throw new ValidationError('Mode harus equal atau rank')
    const note = cleanChat(p.message ?? '', true)
    if (note.length > GIVEAWAY_NOTE_MAX) throw new ValidationError(`Pesan maksimal ${GIVEAWAY_NOTE_MAX} karakter`)
    const amounts = splitGiveaway(total, winners, p.mode as GiveawayMode)

    const out = await inTx(this.pool, async c => {
      const g = await c.query(
        'INSERT INTO giveaways (sender_id, total, winners, mode, amounts, expires_at) VALUES ($1, $2, $3, $4, $5::bigint[], $6) RETURNING id',
        [userId, total, winners, p.mode, amounts, new Date(Date.now() + GIVEAWAY_TTL_MS)]
      )
      const id = Number(g.rows[0].id)
      const paid = await postCoins(c, userId, -total, 'give', `gv:${id}`, `Giveaway untuk ${winners} orang`)
      const m = await c.query('INSERT INTO chat_messages (user_id, body, giveaway_id) VALUES ($1, $2, $3) RETURNING id', [userId, note, id])
      return { messageId: Number(m.rows[0].id), balance: paid?.balance ?? 0 }
    })
    await this.pool.query('DELETE FROM chat_messages WHERE id <= (SELECT id FROM chat_messages ORDER BY id DESC OFFSET $1 LIMIT 1)', [CHAT_KEEP]).catch(() => {})
    return out
  }

  async claim(userId: number, id: number): Promise<{ amount: number; rank: number; balance: number }> {
    try {
      return await inTx(this.pool, async c => {
        const { rows } = await c.query(
          `SELECT g.sender_id, g.amounts, g.claimed, g.winners, g.status, g.expires_at, COALESCE(NULLIF(u.display_name, ''), u.username) AS sender_name
             FROM giveaways g JOIN users u ON u.id = g.sender_id WHERE g.id = $1 FOR UPDATE OF g`,
          [id]
        )
        const g = rows[0]
        if (!g) throw new NotFoundError('Giveaway tidak ditemukan')
        if (Number(g.sender_id) === userId) throw new ValidationError('Kamu tidak bisa mengambil giveaway sendiri')
        const had = await c.query('SELECT 1 FROM giveaway_claims WHERE giveaway_id = $1 AND user_id = $2', [id, userId])
        if (had.rows.length) throw new ConflictError('Kamu sudah mengambil giveaway ini')
        if (g.status === 'done') throw new AppError(410, 'GIVEAWAY_EMPTY', 'Yah, sudah habis diambil')
        if (g.status !== 'open' || new Date(g.expires_at).getTime() <= Date.now()) throw new AppError(410, 'GIVEAWAY_ENDED', 'Giveaway sudah berakhir')
        const seq = Number(g.claimed) + 1
        const amount = Number((g.amounts as string[])[seq - 1])
        const ins = await c.query('INSERT INTO giveaway_claims (giveaway_id, user_id, seq, amount) VALUES ($1, $2, $3, $4) ON CONFLICT DO NOTHING RETURNING seq', [id, userId, seq, amount])
        if (!ins.rows.length) throw new ConflictError('Kamu sudah mengambil giveaway ini')
        await c.query("UPDATE giveaways SET claimed = $2, status = CASE WHEN $2 >= winners THEN 'done' ELSE status END WHERE id = $1", [id, seq])
        const paid = await postCoins(c, userId, amount, 'giveclaim', `gv:${id}`, `Giveaway dari ${g.sender_name}`)
        return { amount, rank: seq, balance: paid?.balance ?? 0 }
      })
    } catch (e) {
      if (e instanceof AppError && e.code === 'GIVEAWAY_ENDED') void this.sweep().catch(() => {})
      throw e
    }
  }

  async detail(id: number, viewerId: number): Promise<GiveawayDetail> {
    const g = await this.pool.query(
      `SELECT g.id, g.total, g.winners, g.mode, g.claimed, g.status, g.expires_at, g.sender_id, COALESCE(NULLIF(u.display_name, ''), u.username) AS sender_name
         FROM giveaways g JOIN users u ON u.id = g.sender_id WHERE g.id = $1`,
      [id]
    )
    if (!g.rows[0]) throw new NotFoundError('Giveaway tidak ditemukan')
    const cl = await this.pool.query(
      `SELECT c.user_id, c.seq, c.amount, COALESCE(NULLIF(u.display_name, ''), u.username) AS name, CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END AS avatar_v
         FROM giveaway_claims c JOIN users u ON u.id = c.user_id WHERE c.giveaway_id = $1 ORDER BY c.seq`,
      [id]
    )
    const claims = cl.rows.map((r: Record<string, unknown>): GiveawayClaimer => ({ userId: Number(r.user_id), name: String(r.name), avatarV: Number(r.avatar_v ?? 0), amount: Number(r.amount), seq: Number(r.seq) }))
    return {
      ...giveawayInfo(g.rows[0]),
      sender: { id: Number(g.rows[0].sender_id), name: String(g.rows[0].sender_name) },
      mine: claims.find(x => x.userId === viewerId)?.amount ?? null,
      claims
    }
  }

  async sweepSoon(): Promise<void> {
    const now = Date.now()
    if (now - this.lastSweep < SWEEP_EVERY_MS) return
    this.lastSweep = now
    await this.sweep()
  }

  async sweep(): Promise<number> {
    const { rows } = await this.pool.query("SELECT id FROM giveaways WHERE status = 'open' AND expires_at <= now() ORDER BY expires_at LIMIT 20")
    let n = 0
    for (const r of rows) {
      const refunded = await inTx(this.pool, async c => {
        const q = await c.query("SELECT sender_id, amounts, claimed FROM giveaways WHERE id = $1 AND status = 'open' AND expires_at <= now() FOR UPDATE", [r.id])
        const g = q.rows[0]
        if (!g) return false
        const left = sum((g.amounts as string[]).slice(Number(g.claimed)).map(Number))
        await c.query("UPDATE giveaways SET status = 'expired' WHERE id = $1", [r.id])
        if (left > 0) await postCoins(c, Number(g.sender_id), left, 'giverefund', `gv:${r.id}`, 'Sisa giveaway dikembalikan')
        return true
      }).catch(() => false)
      if (refunded) n++
    }
    await this.purge()
    return n
  }

  private async purge(): Promise<void> {
    await this.pool.query(`DELETE FROM chat_messages WHERE giveaway_id IN (SELECT id FROM giveaways WHERE ${FINISHED_BEFORE_TODAY})`)
    await this.pool.query(`DELETE FROM giveaways WHERE ${FINISHED_BEFORE_TODAY}`)
  }
}
