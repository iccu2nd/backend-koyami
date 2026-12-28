import type { Pool, PoolClient } from 'pg'
import { AppError, NotFoundError, ValidationError } from '../core/errors.js'
import { MAX_COINS } from '../core/coins.js'
import { inTx } from './coins.js'

export class InsufficientDiamondsError extends AppError {
  constructor() {
    super(402, 'INSUFFICIENT_DIAMONDS', 'Diamond tidak cukup')
  }
}

export async function postDiamonds(c: Pick<PoolClient, 'query'>, userId: number, delta: number, kind: string, ref: string | null, note: string | null): Promise<{ balance: number } | null> {
  const { rows } = await c.query('SELECT diamonds FROM users WHERE id = $1 FOR UPDATE', [userId])
  if (!rows[0]) throw new NotFoundError('Akun tidak ditemukan')
  const cur = Number(rows[0].diamonds)
  const next = Math.min(MAX_COINS, cur + delta)
  if (next < 0) throw new InsufficientDiamondsError()
  if (next === cur) return { balance: cur }
  const ins = await c.query('INSERT INTO diamond_transactions (user_id, delta, balance, kind, ref, note) VALUES ($1, $2, $3, $4, $5, $6) ON CONFLICT DO NOTHING RETURNING id', [userId, next - cur, next, kind, ref, note])
  if (!ins.rows.length) return null
  await c.query('UPDATE users SET diamonds = $2 WHERE id = $1', [userId, next])
  return { balance: next }
}

export const adjustDiamonds = (pool: Pool, userId: number, p: { balance?: number; delta?: number }, note?: string | null): Promise<number> => {
  if ([p.balance, p.delta].filter(v => v !== undefined).length !== 1) throw new ValidationError('Isi salah satu: balance atau delta')
  return inTx(pool, async c => {
    const { rows } = await c.query('SELECT diamonds FROM users WHERE id = $1 FOR UPDATE', [userId])
    if (!rows[0]) throw new NotFoundError('User tidak ditemukan')
    const delta = p.balance !== undefined ? p.balance - Number(rows[0].diamonds) : (p.delta as number)
    if (Number(rows[0].diamonds) + delta < 0) throw new ValidationError('Saldo tidak boleh minus')
    return (await postDiamonds(c, userId, delta, 'admin', null, note?.trim() || 'Diubah admin'))!.balance
  })
}
