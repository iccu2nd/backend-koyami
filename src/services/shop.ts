import type { Pool } from 'pg'
import { AppError, ConflictError, NotFoundError, ValidationError } from '../core/errors.js'
import { CARDS, discountable, FRAMES, isPremiumSql, premiumPrice, THEMES } from '../core/premium.js'
import { inTx, postCoins } from './coins.js'
import { freeLeftSql, MAX_SHIELDS } from './shield.js'

export const ITEM_KINDS = ['premium', 'frame', 'theme', 'card', 'shield', 'ticket'] as const
export type ItemKind = (typeof ITEM_KINDS)[number]
const ITEM_ID_RE = /^[a-z0-9_]{2,40}$/
const REQUEST_ID_RE = /^[A-Za-z0-9_-]{8,64}$/

export interface ShopItem {
  id: string
  kind: ItemKind
  name: string
  description: string
  price: number
  listPrice?: number
  payload: Record<string, unknown>
  owned: boolean
}

export interface AdminShopItem extends ShopItem {
  active: boolean
  sort: number
  availableUntil: number | null
}

export interface Purchase {
  id: number
  itemId: string
  name: string
  kind: string
  price: number
  at: number
}

export interface BuyResult {
  duplicate: boolean
  balance: number
  item: ShopItem
}

/** Bingkai bergerak: tidak dijual, gratis selama akun Premium. */
const PREMIUM_FRAMES = ['leopard', 'kelinci', 'mata', 'tangan', 'tengkorak', 'venom', 'berry_bunny', 'cat_ears_noir', 'hunny_bunnies', 'lone_wolf', 'lunar_wolf', 'neon_cat_hoodie', 'pochacco', 'ribbon_kitten', 'rose_filigree']
const isPremiumFrame = (it: ShopItem): boolean => (it.kind === 'frame' && PREMIUM_FRAMES.includes(String(it.payload.id))) || ((it.kind === 'frame' || it.kind === 'theme') && it.payload.premium === true)

export const ownedKey = (kind: string, payload: Record<string, unknown>): string | null => (kind === 'frame' || kind === 'theme' || kind === 'card' ? `${kind}:${String(payload.id ?? '')}` : null)

export function checkPayload(kind: string, payload: unknown): Record<string, unknown> {
  const p = (payload && typeof payload === 'object' ? payload : {}) as Record<string, unknown>
  if (kind === 'premium') {
    const days = Number(p.days)
    if (!Number.isInteger(days) || days < 1 || days > 3650) throw new ValidationError('premium: payload.days harus bilangan bulat 1–3650')
    return { days }
  }
  if (kind === 'frame') {
    if (!(FRAMES as readonly unknown[]).includes(p.id)) throw new ValidationError(`frame: payload.id harus salah satu dari ${FRAMES.join(', ')}`)
    return p.premium === true ? { id: p.id, premium: true } : { id: p.id }
  }
  if (kind === 'theme') {
    if (!(THEMES as readonly unknown[]).includes(p.id)) throw new ValidationError(`theme: payload.id harus salah satu dari ${THEMES.join(', ')}`)
    return p.premium === true ? { id: p.id, premium: true } : { id: p.id }
  }
  if (kind === 'card') {
    if (!(CARDS as readonly unknown[]).includes(p.id)) throw new ValidationError(`card: payload.id harus salah satu dari ${CARDS.join(', ')}`)
    return { id: p.id }
  }
  if (kind === 'shield') return {}
  if (kind === 'ticket') {
    const chapters = Number(p.chapters)
    if (!Number.isInteger(chapters) || chapters < 1 || chapters > 100) throw new ValidationError('ticket: payload.chapters harus bilangan bulat 1–100')
    return { chapters }
  }
  throw new ValidationError(`kind harus salah satu dari ${ITEM_KINDS.join(', ')}`)
}

const withDiscount = (it: ShopItem, prem: boolean): ShopItem => {
  if (isPremiumFrame(it)) return { ...it, owned: it.owned || prem }
  return prem && discountable(it.kind) ? { ...it, price: premiumPrice(it.price), listPrice: it.price } : it
}

const toItem = (r: Record<string, unknown>, owned: string[]): ShopItem => {
  const payload = (r.payload ?? {}) as Record<string, unknown>
  const key = ownedKey(String(r.kind), payload)
  return {
    id: String(r.id),
    kind: r.kind as ItemKind,
    name: String(r.name),
    description: String(r.description ?? ''),
    price: Number(r.price),
    payload,
    owned: key !== null && owned.includes(key)
  }
}

const untilMs = (v: unknown): number | null => (v ? new Date(v as string).getTime() : null)
const expired = (v: unknown): boolean => { const t = untilMs(v); return t !== null && t <= Date.now() }

export class ShopService {
  constructor(private readonly pool: Pool) {}

  async list(userId: number | null): Promise<{ coins: number | null; shields: number; freeShields: number; tickets: number; items: ShopItem[] }> {
    const [items, me] = await Promise.all([
      this.pool.query('SELECT id, kind, name, description, price, payload, available_until FROM shop_items WHERE active ORDER BY sort, id'),
      userId ? this.pool.query(`SELECT coins, owned_styles, streak_shields, ${freeLeftSql} AS free_shields, dl_tickets, ${isPremiumSql()} AS prem FROM users WHERE id = $1`, [userId]) : Promise.resolve({ rows: [] as Record<string, unknown>[] })
    ])
    const owned = (me.rows[0]?.owned_styles as string[] | undefined) ?? []
    return { coins: me.rows[0] ? Number(me.rows[0].coins) : null, shields: Number(me.rows[0]?.streak_shields ?? 0), freeShields: Number(me.rows[0]?.free_shields ?? 0), tickets: Number(me.rows[0]?.dl_tickets ?? 0), // Item musiman yang sudah lewat hanya tetap tampil untuk yang sudah memilikinya (supaya masih bisa dipakai).
    items: items.rows.map(r => ({ it: toItem(r, owned), gone: expired(r.available_until) })).filter(x => !x.gone || x.it.owned).map(x => withDiscount(x.it, me.rows[0]?.prem === true)) }
  }

  async buy(userId: number, itemId: unknown, requestId?: unknown): Promise<BuyResult> {
    if (typeof itemId !== 'string' || !ITEM_ID_RE.test(itemId)) throw new ValidationError('itemId tidak valid')
    if (requestId !== undefined && requestId !== null && (typeof requestId !== 'string' || !REQUEST_ID_RE.test(requestId))) throw new ValidationError('requestId tidak valid (8–64 karakter: huruf, angka, _ atau -)')
    const reqId = typeof requestId === 'string' ? requestId : null

    return inTx(this.pool, async c => {
      const u = await c.query(`SELECT coins, premium, owned_styles, streak_shields, ${isPremiumSql()} AS prem FROM users WHERE id = $1 FOR UPDATE`, [userId])
      if (!u.rows[0]) throw new NotFoundError('Akun tidak ditemukan')
      const owned = (u.rows[0].owned_styles as string[] | null) ?? []
      const it = await c.query('SELECT id, kind, name, description, price, payload FROM shop_items WHERE id = $1 AND active AND (available_until IS NULL OR available_until > now())', [itemId])
      if (!it.rows[0]) throw new NotFoundError('Item tidak tersedia')
      const row = it.rows[0] as Record<string, unknown>
      const item = withDiscount(toItem(row, owned), u.rows[0].prem === true)

      if (reqId) {
        const dup = await c.query(`SELECT balance FROM coin_transactions WHERE user_id = $1 AND kind = 'purchase' AND ref = $2`, [userId, reqId])
        if (dup.rows[0]) return { duplicate: true, balance: Number(u.rows[0].coins), item }
      }
      if (item.owned) throw new ConflictError('Kamu sudah memiliki item ini')
      if (isPremiumFrame(item)) throw new AppError(403, 'PREMIUM_REQUIRED', 'Item ini gratis khusus Koyami Premium')
      if (item.kind === 'premium' && u.rows[0].premium === true) throw new ConflictError('Akunmu sudah Koyami Plus permanen')
      if (item.kind === 'shield' && Number(u.rows[0].streak_shields) >= MAX_SHIELDS) throw new ConflictError(`Pelindung Streak sudah penuh (maksimal ${MAX_SHIELDS})`)
      if (item.kind === 'ticket' && u.rows[0].prem === true) throw new ConflictError('Akun Premium sudah bisa unduh tanpa batas')
      let payload: Record<string, unknown>
      try {
        payload = checkPayload(item.kind, item.payload)
      } catch {
        throw new AppError(500, 'ITEM_INVALID', 'Item ini sedang bermasalah, coba lagi nanti')
      }

      const posted = await postCoins(c, userId, -item.price, 'purchase', reqId, `Beli ${item.name}`)
      if (!posted) return { duplicate: true, balance: Number(u.rows[0].coins), item }

      if (item.kind === 'premium') {
        await c.query(`UPDATE users SET premium_until = GREATEST(COALESCE(premium_until, now()), now()) + make_interval(days => $2::int) WHERE id = $1`, [userId, payload.days])
      } else if (item.kind === 'shield') {
        await c.query('UPDATE users SET streak_shields = streak_shields + 1 WHERE id = $1', [userId])
      } else if (item.kind === 'ticket') {
        await c.query('UPDATE users SET dl_tickets = dl_tickets + $2::int WHERE id = $1', [userId, payload.chapters])
      } else {
        await c.query('UPDATE users SET owned_styles = array_append(owned_styles, $2::text) WHERE id = $1', [userId, ownedKey(item.kind, payload)])
      }
      await c.query('INSERT INTO shop_purchases (user_id, item_id, item_name, kind, price) VALUES ($1, $2, $3, $4, $5)', [userId, item.id, item.name, item.kind, item.price])
      return { duplicate: false, balance: posted.balance, item: { ...item, owned: ownedKey(item.kind, payload) !== null } }
    })
  }

  async purchases(userId: number, limit = 30): Promise<Purchase[]> {
    const { rows } = await this.pool.query('SELECT id, item_id, item_name, kind, price, created_at FROM shop_purchases WHERE user_id = $1 ORDER BY id DESC LIMIT $2', [userId, Math.max(1, Math.min(100, Math.floor(limit)))])
    return rows.map((r: Record<string, unknown>) => ({ id: Number(r.id), itemId: String(r.item_id), name: String(r.item_name), kind: String(r.kind), price: Number(r.price), at: new Date(r.created_at as string).getTime() }))
  }

  async adminList(): Promise<AdminShopItem[]> {
    const { rows } = await this.pool.query('SELECT id, kind, name, description, price, payload, active, sort, available_until FROM shop_items ORDER BY sort, id')
    return rows.map((r: Record<string, unknown>) => ({ ...toItem(r, []), active: r.active === true, sort: Number(r.sort), availableUntil: untilMs(r.available_until) }))
  }

  async adminUpsert(id: string, b: { kind: string; name: string; description?: string; price: number; payload: unknown; active?: boolean; sort?: number; availableUntil?: number | null }): Promise<AdminShopItem> {
    if (!ITEM_ID_RE.test(id)) throw new ValidationError('id item: 2–40 karakter, huruf kecil/angka/_')
    const name = String(b.name ?? '').trim()
    if (!name || name.length > 60) throw new ValidationError('Nama item 1–60 karakter')
    if (!Number.isInteger(b.price) || b.price < 1 || b.price > 1_000_000_000) throw new ValidationError('Harga harus bilangan bulat ≥ 1')
    const payload = checkPayload(b.kind, b.payload)
    const { rows } = await this.pool.query(
      `INSERT INTO shop_items (id, kind, name, description, price, payload, active, sort, available_until) VALUES ($1, $2, $3, $4, $5, $6::jsonb, $7, $8, to_timestamp($9::bigint / 1000.0))
       ON CONFLICT (id) DO UPDATE SET kind = EXCLUDED.kind, name = EXCLUDED.name, description = EXCLUDED.description, price = EXCLUDED.price,
         payload = EXCLUDED.payload, active = EXCLUDED.active, sort = EXCLUDED.sort,
         available_until = CASE WHEN $10::boolean THEN EXCLUDED.available_until ELSE shop_items.available_until END
       RETURNING id, kind, name, description, price, payload, active, sort, available_until`,
      [id, b.kind, name, (b.description ?? '').trim().slice(0, 200), b.price, JSON.stringify(payload), b.active !== false, b.sort ?? 0, b.availableUntil ?? null, b.availableUntil !== undefined]
    )
    return { ...toItem(rows[0], []), active: rows[0].active === true, sort: Number(rows[0].sort), availableUntil: untilMs(rows[0].available_until) }
  }

  async adminDeactivate(id: string): Promise<boolean> {
    const { rowCount } = await this.pool.query('UPDATE shop_items SET active = false WHERE id = $1', [id])
    return (rowCount ?? 0) > 0
  }
}
