import type { Pool, PoolClient } from 'pg'
import { AppError, NotFoundError, ValidationError } from '../core/errors.js'
import { isPremiumSql } from '../core/premium.js'
import { COIN_RULES, MAX_COINS, SEASON_REWARD, earnAmount, streakBonusFor, streakRef, type CoinEarnKind } from '../core/coins.js'

export class InsufficientCoinsError extends AppError {
  constructor() {
    super(402, 'INSUFFICIENT_COINS', 'Coins tidak cukup')
  }
}

export interface CoinTx {
  id: number
  /** + masuk / - keluar */
  delta: number
  /** saldo sesudah transaksi */
  balance: number
  kind: string
  note: string
  /** epoch ms */
  at: number
}

type Q = Pick<PoolClient, 'query'>

/** Jalankan `fn` dalam satu transaksi (ROLLBACK otomatis bila gagal). */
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

/**
 * Ubah saldo + catat di buku besar. HARUS dipanggil di dalam transaksi: baris user dikunci (FOR UPDATE), jadi dua
 * transaksi bersamaan untuk satu akun berjalan bergantian dan saldo tidak bisa minus.
 * - saldo akhir < 0 -> InsufficientCoinsError (402)
 * - (user, kind, ref) sudah pernah tercatat -> null (tidak ada yang berubah; aman dipanggil ulang)
 */
export async function postCoins(c: Q, userId: number, delta: number, kind: string, ref: string | null, note: string | null): Promise<{ balance: number } | null> {
  const { rows } = await c.query('SELECT coins FROM users WHERE id = $1 FOR UPDATE', [userId])
  if (!rows[0]) throw new NotFoundError('Akun tidak ditemukan')
  const cur = Number(rows[0].coins)
  const next = Math.min(MAX_COINS, cur + delta)
  if (next < 0) throw new InsufficientCoinsError()
  const real = next - cur // beda dari delta bila terpotong batas saldo
  if (real === 0) return { balance: cur }
  const ins = await c.query(
    `INSERT INTO coin_transactions (user_id, delta, balance, kind, ref, note) VALUES ($1, $2, $3, $4, $5, $6) ON CONFLICT DO NOTHING RETURNING id`,
    [userId, real, next, kind, ref, note]
  )
  if (!ins.rows.length) return null
  await c.query('UPDATE users SET coins = $2 WHERE id = $1', [userId, next])
  return { balance: next }
}

export class CoinService {
  constructor(private readonly pool: Pool) {}

  async balance(userId: number): Promise<number> {
    const { rows } = await this.pool.query('SELECT coins FROM users WHERE id = $1', [userId])
    if (!rows[0]) throw new NotFoundError('Akun tidak ditemukan')
    return Number(rows[0].coins)
  }

  /** Coins harian otomatis (`daily` / `readday`); `ref` = penanda unik (mis. tanggal WIB) -> sekali per ref. Premium dapat pengali. Mengembalikan Coins yang masuk (0 = sudah pernah). */
  async earn(userId: number, kind: CoinEarnKind, ref: string): Promise<number> {
    return inTx(this.pool, async c => {
      const { rows } = await c.query(`SELECT ${isPremiumSql()} AS premium FROM users WHERE id = $1`, [userId])
      if (!rows[0]) return 0
      const amount = earnAmount(COIN_RULES[kind], rows[0].premium === true)
      const r = await postCoins(c, userId, amount, kind, ref, null)
      return r ? amount : 0
    })
  }

  /** Bonus tonggak streak (7/14/30/60/100 hari). Dipanggil dengan streak terbaru; hanya tonggak yang tepat dicapai yang memberi Coins, sekali per rangkaian. */
  async streakBonus(userId: number, current: number, readToday: boolean, now = Date.now()): Promise<number> {
    const amount = readToday ? streakBonusFor(current) : 0
    if (!amount) return 0
    return inTx(this.pool, async c => ((await postCoins(c, userId, amount, 'streak', streakRef(current, now), `Streak ${current} hari`)) ? amount : 0))
  }

  /** Hadiah juara season untuk Top 3 (idempotent: aman dijalankan ulang). Mengembalikan jumlah penerima baru. */
  async rewardSeason(season: number): Promise<number> {
    const { rows } = await this.pool.query('SELECT rank, user_id FROM season_winners WHERE season = $1 ORDER BY rank', [season])
    let n = 0
    for (const r of rows as { rank: number; user_id: number }[]) {
      const amount = SEASON_REWARD[Number(r.rank)]
      if (!amount) continue
      const done = await inTx(this.pool, c => postCoins(c, Number(r.user_id), amount, 'season', `s${season}`, `Juara season ${season} (peringkat ${r.rank})`))
      if (done) n++
    }
    return n
  }

  /** Riwayat terbaru dulu. `before` = id transaksi terakhir yang sudah dimuat (paging). */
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

  /** Owner: atur saldo (`balance`) atau tambah/kurangi (`delta`). Mengembalikan saldo baru; tercatat di buku besar (kind `admin`). */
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
