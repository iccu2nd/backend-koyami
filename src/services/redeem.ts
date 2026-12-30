import { randomBytes } from 'node:crypto'
import type { Pool } from 'pg'
import { AppError, ConflictError, NotFoundError, ValidationError } from '../core/errors.js'
import { inTx, postCoins } from './coins.js'

export interface NewCode {
  code?: string
  rewardType: 'premium' | 'coins'
  rewardAmount: number
  maxUses: number
  days: number
  bonusCoins?: number
}

const normalize = (s: string): string => s.trim().toUpperCase()

const toCode = (r: Record<string, any>) => ({
  id: Number(r.id),
  code: String(r.code),
  rewardType: String(r.reward_type),
  rewardAmount: Number(r.reward_amount),
  bonusCoins: Number(r.bonus_coins ?? 0),
  maxUses: Number(r.max_uses),
  uses: Number(r.uses ?? 0),
  expiresAt: new Date(r.expires_at).getTime()
})

export class RedeemService {
  constructor(private readonly pool: Pool) {}

  async redeem(userId: number, input: string) {
    return inTx(this.pool, async c => {
      // FOR UPDATE: batas pemakaian tidak bisa terlewati oleh penukaran bersamaan.
      const { rows } = await c.query('SELECT * FROM redeem_codes WHERE code = $1 AND expires_at > now() FOR UPDATE', [normalize(input)])
      if (!rows[0]) throw new NotFoundError('Kode salah atau sudah kedaluwarsa')
      const k = toCode(rows[0])
      const n = await c.query('SELECT count(*)::int AS n FROM redeem_uses WHERE code_id = $1', [k.id])
      if (Number(n.rows[0].n) >= k.maxUses) throw new AppError(410, 'CODE_USED_UP', 'Kode sudah habis dipakai')
      const ins = await c.query('INSERT INTO redeem_uses (code_id, user_id) VALUES ($1, $2) ON CONFLICT DO NOTHING RETURNING user_id', [k.id, userId])
      if (!ins.rows.length) throw new ConflictError('Kamu sudah memakai kode ini')
      if (k.rewardType === 'premium') {
        await c.query('UPDATE users SET premium_until = GREATEST(COALESCE(premium_until, now()), now()) + make_interval(days => $2::int) WHERE id = $1', [userId, k.rewardAmount])
        if (k.bonusCoins > 0) await postCoins(c, userId, k.bonusCoins, 'redeem', `rd:${k.id}`, `Bonus kode redeem ${k.code}`)
      } else {
        await postCoins(c, userId, k.rewardAmount, 'redeem', `rd:${k.id}`, `Kode redeem ${k.code}`)
      }
      return { rewardType: k.rewardType, rewardAmount: k.rewardAmount, bonusCoins: k.rewardType === 'premium' ? k.bonusCoins : 0 }
    })
  }

  async list() {
    const { rows } = await this.pool.query(
      `SELECT k.*, (SELECT count(*) FROM redeem_uses u WHERE u.code_id = k.id) AS uses
         FROM redeem_codes k ORDER BY k.created_at DESC LIMIT 100`
    )
    return rows.map(toCode)
  }

  async create(p: NewCode) {
    const code = normalize(p.code ?? '') || randomBytes(5).toString('hex').toUpperCase()
    if (!/^[A-Z0-9-]{4,32}$/.test(code)) throw new ValidationError('Kode 4 sampai 32 karakter: huruf, angka, atau tanda hubung')
    if (p.rewardType === 'premium' && p.rewardAmount > 365) throw new ValidationError('Koyami Plus maksimal 365 hari')
    const { rows } = await this.pool.query(
      `INSERT INTO redeem_codes (code, reward_type, reward_amount, max_uses, expires_at, bonus_coins)
       VALUES ($1, $2, $3, $4, now() + make_interval(days => $5::int), $6) ON CONFLICT (code) DO NOTHING RETURNING *`,
      [code, p.rewardType, p.rewardAmount, p.maxUses, p.days, p.rewardType === 'premium' ? p.bonusCoins ?? 0 : 0]
    )
    if (!rows[0]) throw new ConflictError('Kode itu sudah ada')
    return toCode(rows[0])
  }

  /** Siapa saja yang sudah memakai satu kode (terbaru dulu). */
  async uses(id: number) {
    const { rows } = await this.pool.query(
      `SELECT u.id, u.username, COALESCE(u.display_name, '') AS display_name, r.used_at
         FROM redeem_uses r JOIN users u ON u.id = r.user_id
        WHERE r.code_id = $1 ORDER BY r.used_at DESC LIMIT 200`,
      [id]
    )
    return rows.map((r: Record<string, any>) => ({ userId: Number(r.id), username: String(r.username), displayName: String(r.display_name), usedAt: new Date(r.used_at).getTime() }))
  }

  async remove(id: number): Promise<boolean> {
    const r = await this.pool.query('DELETE FROM redeem_codes WHERE id = $1', [id])
    return (r.rowCount ?? 0) > 0
  }
}
