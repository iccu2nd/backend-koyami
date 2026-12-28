import type { Pool, PoolClient } from 'pg'
import { AppError, NotFoundError, ValidationError } from '../core/errors.js'
import { MAX_COINS } from '../core/coins.js'
import { adjustDiamonds } from './diamonds.js'

export interface Mission {
  id: string
  title: string
  target: number
  reward: number
  progress: number
  claimed: boolean
}

export class InsufficientCoinsError extends AppError {
  constructor() {
    super(402, 'INSUFFICIENT_COINS', 'Coins tidak cukup')
  }
}

export interface CoinTx {
  id: number
  delta: number
  balance: number
  kind: string
  note: string
  at: number
}

type Q = Pick<PoolClient, 'query'>

export async function inTx<T>(pool: Pool, fn: (c: PoolClient) => Promise<T>): Promise<T> {
  const c = await pool.connect()
  try {
    await c.query('BEGIN')
    const r = await fn(c)
    await c.query('COMMIT')
    return r
  } catch (e) {
    await c.query('ROLLBACK').catch(() => undefined)
    throw e
  } finally {
    c.release()
  }
}

export async function postCoins(c: Q, userId: number, delta: number, kind: string, ref: string | null, note: string | null): Promise<{ balance: number } | null> {
  const { rows } = await c.query('SELECT coins FROM users WHERE id = $1 FOR UPDATE', [userId])
  if (!rows[0]) throw new NotFoundError('Akun tidak ditemukan')
  const cur = Number(rows[0].coins)
  const next = Math.min(MAX_COINS, cur + delta)
  if (next < 0) throw new InsufficientCoinsError()
  const real = next - cur
  if (real === 0) return { balance: cur }
  const ins = await c.query(
    `INSERT INTO coin_transactions (user_id, delta, balance, kind, ref, note) VALUES ($1, $2, $3, $4, $5, $6) ON CONFLICT DO NOTHING RETURNING id`,
    [userId, real, next, kind, ref, note]
  )
  if (!ins.rows.length) return null
  await c.query('UPDATE users SET coins = $2 WHERE id = $1', [userId, next])
  return { balance: next }
}

/** Misi harian (reset 00.00 WIB). Progres dihitung dari data server, bukan dari laporan app. */
export const MISSIONS = [
  { id: 'daily', title: 'Buka aplikasi hari ini', target: 1, reward: 5, src: 'daily' },
  { id: 'read5', title: 'Baca 5 chapter', target: 5, reward: 10, src: 'chapter' },
  { id: 'read15', title: 'Baca 15 chapter', target: 15, reward: 20, src: 'chapter' },
  { id: 'read30', title: 'Baca 30 chapter', target: 30, reward: 30, src: 'chapter' },
  { id: 'comment', title: 'Tulis 1 komentar', target: 1, reward: 5, src: 'comment' },
  { id: 'comment3', title: 'Tulis 3 komentar', target: 3, reward: 10, src: 'comment' },
  { id: 'bookmark', title: 'Simpan 1 komik', target: 1, reward: 5, src: 'bookmark' },
  { id: 'bookmark3', title: 'Simpan 3 komik', target: 3, reward: 10, src: 'bookmark' },
  { id: 'liked3', title: 'Dapat 3 suka di komentar', target: 3, reward: 10, src: 'liked' }
] as const

const TODAY = `(now() AT TIME ZONE 'Asia/Jakarta')::date`

export class CoinService {
  async missions(userId: number, c: Q = this.pool): Promise<Mission[]> {
    const { rows } = await c.query(
      `SELECT
         (SELECT count(*) FROM coin_transactions WHERE user_id = $1::int AND kind = 'chapter' AND (created_at AT TIME ZONE 'Asia/Jakarta')::date = ${TODAY}) AS chapter,
         (SELECT count(*) FROM xp_events WHERE user_id = $1::int AND kind = 'comment' AND day = ${TODAY}) AS comment,
         (SELECT count(*) FROM xp_events WHERE user_id = $1::int AND kind = 'bookmark' AND day = ${TODAY}) AS bookmark,
         (SELECT count(*) FROM xp_events WHERE user_id = $1::int AND kind = 'daily' AND day = ${TODAY}) AS daily,
         (SELECT count(*) FROM xp_events WHERE user_id = $1::int AND kind = 'liked' AND day = ${TODAY}) AS liked,
         ARRAY(SELECT ref FROM coin_transactions WHERE user_id = $1::int AND kind = 'mission' AND ref LIKE ${TODAY}::text || ':%') AS claimed`,
      [userId]
    )
    const row = rows[0] ?? {}
    const claimed: string[] = row.claimed ?? []
    return MISSIONS.map(m => ({
      id: m.id,
      title: m.title,
      target: m.target,
      reward: m.reward,
      progress: Math.min(m.target, Number(row[m.src] ?? 0)),
      claimed: claimed.some(ref => ref.endsWith(':' + m.id))
    }))
  }

  async claimMission(userId: number, id: string): Promise<{ reward: number; balance: number }> {
    return inTx(this.pool, async c => {
      await c.query('SELECT 1 FROM users WHERE id = $1::int FOR UPDATE', [userId])
      const m = (await this.missions(userId, c)).find(x => x.id === id)
      if (!m) throw new NotFoundError('Misi tidak ditemukan')
      if (m.claimed) throw new ValidationError('Hadiah misi ini sudah diklaim')
      if (m.progress < m.target) throw new ValidationError('Misi belum selesai')
      const day = (await c.query(`SELECT ${TODAY}::text AS d`)).rows[0].d
      const res = await postCoins(c, userId, m.reward, 'mission', `${day}:${m.id}`, `Misi: ${m.title}`)
      if (!res) throw new ValidationError('Hadiah misi ini sudah diklaim')
      return { reward: m.reward, balance: res.balance }
    })
  }

  constructor(private readonly pool: Pool) {}

  adjustDiamonds(userId: number, p: { balance?: number; delta?: number }, note?: string | null): Promise<number> {
    return adjustDiamonds(this.pool, userId, p, note)
  }

  async balance(userId: number): Promise<number> {
    const { rows } = await this.pool.query('SELECT coins FROM users WHERE id = $1', [userId])
    if (!rows[0]) throw new NotFoundError('Akun tidak ditemukan')
    return Number(rows[0].coins)
  }

  async history(userId: number, limit = 30, before?: number): Promise<{ items: CoinTx[]; next: number | null }> {
    const lim = Math.max(1, Math.min(100, Math.floor(limit)))
    const { rows } = await this.pool.query(
      `SELECT id, delta, balance, kind, note, created_at FROM coin_transactions
        WHERE user_id = $1 AND ($2::bigint IS NULL OR id < $2::bigint) ORDER BY id DESC LIMIT $3`,
      [userId, before ?? null, lim + 1]
    )
    const page = rows.slice(0, lim)
    const items = page.map((r: Record<string, unknown>) => ({
      id: Number(r.id),
      delta: Number(r.delta),
      balance: Number(r.balance),
      kind: String(r.kind),
      note: String(r.note ?? ''),
      at: new Date(r.created_at as string).getTime()
    }))
    return { items, next: rows.length > lim ? items[items.length - 1].id : null }
  }

  async adminAdjust(userId: number, p: { balance?: number; delta?: number }, note?: string | null): Promise<number> {
    if ([p.balance, p.delta].filter(v => v !== undefined).length !== 1) throw new ValidationError('Isi salah satu: balance atau delta')
    return inTx(this.pool, async c => {
      const { rows } = await c.query('SELECT coins FROM users WHERE id = $1 FOR UPDATE', [userId])
      if (!rows[0]) throw new NotFoundError('User tidak ditemukan')
      const cur = Number(rows[0].coins)
      const target = p.balance !== undefined ? Math.min(MAX_COINS, p.balance) : cur + (p.delta as number)
      if (target < 0) throw new ValidationError('Saldo tidak boleh minus')
      if (target === cur) return cur
      const r = await postCoins(c, userId, target - cur, 'admin', null, (note ?? '').trim().slice(0, 200) || 'Penyesuaian admin')
      return r ? r.balance : cur
    })
  }
}
