import type { Pool } from 'pg'
import { AppError, ConflictError, NotFoundError, ValidationError } from '../core/errors.js'
import { CARDS, discountable, FRAMES, isPremiumSql, premiumPrice, THEMES } from '../core/premium.js'
import { inTx, postCoins } from './coins.js'

export const ITEM_KINDS = ['premium', 'frame', 'theme', 'card'] as const
export type ItemKind = (typeof ITEM_KINDS)[number]
const ITEM_ID_RE = /^[a-z0-9_]{2,40}$/
const REQUEST_ID_RE = /^[A-Za-z0-9_-]{8,64}$/

export interface ShopItem {
  id: string
  kind: ItemKind
  name: string
  description: string
  /** harga dalam Coins yang harus dibayar (sudah didiskon bila Premium aktif) */
  price: number
  /** harga normal; hanya ada bila `price` didiskon */
  listPrice?: number
  /** premium: { days }, frame/theme: { id } */
  payload: Record<string, unknown>
  /** frame/theme yang sudah dimiliki (premium selalu false: boleh dibeli berulang) */
  owned: boolean
}

export interface AdminShopItem extends ShopItem {
  active: boolean
  sort: number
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
  /** true = permintaan yang sama (requestId) sudah diproses sebelumnya; tidak ditagih lagi */
  duplicate: boolean
  balance: number
  item: ShopItem
}

/** Kunci kepemilikan di users.owned_styles; null untuk item yang bisa dibeli berulang. */
export const ownedKey = (kind: string, payload: Record<string, unknown>): string | null => (kind === 'frame' || kind === 'theme' || kind === 'card' ? `${kind}:${String(payload.id ?? '')}` : null)

/** Periksa kecocokan jenis & payload item (dipakai saat owner menyimpan item dan saat pembelian). Mengembalikan payload yang sudah dibersihkan. */
export function checkPayload(kind: string, payload: unknown): Record<string, unknown> {
  const p = (payload && typeof payload === 'object' ? payload : {}) as Record<string, unknown>
  if (kind === 'premium') {
    const days = Number(p.days)
    if (!Number.isInteger(days) || days < 1 || days > 3650) throw new ValidationError('premium: payload.days harus bilangan bulat 1–3650')
    return { days }
  }
  if (kind === 'frame') {
    if (!(FRAMES as readonly unknown[]).includes(p.id)) throw new ValidationError(`frame: payload.id harus salah satu dari ${FRAMES.join(', ')}`)
    return { id: p.id }
  }
  if (kind === 'theme') {
    if (!(THEMES as readonly unknown[]).includes(p.id)) throw new ValidationError(`theme: payload.id harus salah satu dari ${THEMES.join(', ')}`)
    return { id: p.id }
  }
  if (kind === 'card') {
    if (!(CARDS as readonly unknown[]).includes(p.id)) throw new ValidationError(`card: payload.id harus salah satu dari ${CARDS.join(', ')}`)
    return { id: p.id }
  }
  throw new ValidationError(`kind harus salah satu dari ${ITEM_KINDS.join(', ')}`)
}

/** Premium aktif: frame, tema & kartu lebih murah. `listPrice` = harga normal. */
const withDiscount = (it: ShopItem, prem: boolean): ShopItem => (prem && discountable(it.kind) ? { ...it, price: premiumPrice(it.price), listPrice: it.price } : it)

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

export class ShopService {
  constructor(private readonly pool: Pool) {}

  /** Katalog aktif + saldo & status kepemilikan (bila `userId` ada). */
  async list(userId: number | null): Promise<{ coins: number | null; items: ShopItem[] }> {
    const [items, me] = await Promise.all([
      this.pool.query('SELECT id, kind, name, description, price, payload FROM shop_items WHERE active ORDER BY sort, id'),
      userId ? this.pool.query(`SELECT coins, owned_styles, ${isPremiumSql()} AS prem FROM users WHERE id = $1`, [userId]) : Promise.resolve({ rows: [] as Record<string, unknown>[] })
    ])
    const owned = (me.rows[0]?.owned_styles as string[] | undefined) ?? []
    return { coins: me.rows[0] ? Number(me.rows[0].coins) : null, items: items.rows.map(r => withDiscount(toItem(r, owned), me.rows[0]?.prem === true)) }
  }

  /**
   * Beli item dengan Coins. Satu transaksi database: kunci akun -> cek item/kepemilikan -> potong saldo -> terapkan efek -> catat riwayat.
   * Gagal di langkah mana pun = tidak ada yang berubah. `requestId` (opsional, dari app) membuat tap ganda / retry tidak menagih dua kali.
   */
  async buy(userId: number, itemId: unknown, requestId?: unknown): Promise<BuyResult> {
    if (typeof itemId !== 'string' || !ITEM_ID_RE.test(itemId)) throw new ValidationError('itemId tidak valid')
    if (requestId !== undefined && requestId !== null && (typeof requestId !== 'string' || !REQUEST_ID_RE.test(requestId))) throw new ValidationError('requestId tidak valid (8–64 karakter: huruf, angka, _ atau -)')
    const reqId = typeof requestId === 'string' ? requestId : null

    return inTx(this.pool, async c => {
      const u = await c.query(`SELECT coins, premium, owned_styles, ${isPremiumSql()} AS prem FROM users WHERE id = $1 FOR UPDATE`, [userId])
      if (!u.rows[0]) throw new NotFoundError('Akun tidak ditemukan')
      const owned = (u.rows[0].owned_styles as string[] | null) ?? []
      const it = await c.query('SELECT id, kind, name, description, price, payload FROM shop_items WHERE id = $1 AND active', [itemId])
      if (!it.rows[0]) throw new NotFoundError('Item tidak tersedia')
      const row = it.rows[0] as Record<string, unknown>
      const item = withDiscount(toItem(row, owned), u.rows[0].prem === true)

      if (reqId) {
        const dup = await c.query(`SELECT balance FROM coin_transactions WHERE user_id = $1 AND kind = 'purchase' AND ref = $2`, [userId, reqId])
        if (dup.rows[0]) return { duplicate: true, balance: Number(u.rows[0].coins), item }
      }
      if (item.owned) throw new ConflictError('Kamu sudah memiliki item ini')
      if (item.kind === 'premium' && u.rows[0].premium === true) throw new ConflictError('Akunmu sudah Premium permanen')
      let payload: Record<string, unknown>
      try {
        payload = checkPayload(item.kind, item.payload)
      } catch {
        throw new AppError(500, 'ITEM_INVALID', 'Item ini sedang bermasalah, coba lagi nanti') // katalog rusak: jangan menagih
      }

      const posted = await postCoins(c, userId, -item.price, 'purchase', reqId, `Beli ${item.name}`)
      if (!posted) return { duplicate: true, balance: Number(u.rows[0].coins), item }

      if (item.kind === 'premium') {
        await c.query(`UPDATE users SET premium_until = GREATEST(COALESCE(premium_until, now()), now()) + make_interval(days => $2::int) WHERE id = $1`, [userId, payload.days])
      } else {
        await c.query('UPDATE users SET owned_styles = array_append(owned_styles, $2::text) WHERE id = $1', [userId, ownedKey(item.kind, payload)])
      }
      await c.query('INSERT INTO shop_purchases (user_id, item_id, item_name, kind, price) VALUES ($1, $2, $3, $4, $5)', [userId, item.id, item.name, item.kind, item.price])
      return { duplicate: false, balance: posted.balance, item: { ...item, owned: item.kind !== 'premium' } }
    })
  }

  async purchases(userId: number, limit = 30): Promise<Purchase[]> {
    const { rows } = await this.pool.query('SELECT id, item_id, item_name, kind, price, created_at FROM shop_purchases WHERE user_id = $1 ORDER BY id DESC LIMIT $2', [userId, Math.max(1, Math.min(100, Math.floor(limit)))])
    return rows.map((r: Record<string, unknown>) => ({ id: Number(r.id), itemId: String(r.item_id), name: String(r.item_name), kind: String(r.kind), price: Number(r.price), at: new Date(r.created_at as string).getTime() }))
  }

  // ------------------------------------------------------------------ owner

  async adminList(): Promise<AdminShopItem[]> {
    const { rows } = await this.pool.query('SELECT id, kind, name, description, price, payload, active, sort FROM shop_items ORDER BY sort, id')
    return rows.map((r: Record<string, unknown>) => ({ ...toItem(r, []), active: r.active === true, sort: Number(r.sort) }))
  }

  /** Buat/ubah item (upsert berdasarkan id). */
  async adminUpsert(id: string, b: { kind: string; name: string; description?: string; price: number; payload: unknown; active?: boolean; sort?: number }): Promise<AdminShopItem> {
    if (!ITEM_ID_RE.test(id)) throw new ValidationError('id item: 2–40 karakter, huruf kecil/angka/_')
    const name = String(b.name ?? '').trim()
    if (!name || name.length > 60) throw new ValidationError('Nama item 1–60 karakter')
    if (!Number.isInteger(b.price) || b.price < 1 || b.price > 1_000_000_000) throw new ValidationError('Harga harus bilangan bulat ≥ 1')
    const payload = checkPayload(b.kind, b.payload)
    const { rows } = await this.pool.query(
      `INSERT INTO shop_items (id, kind, name, description, price, payload, active, sort) VALUES ($1, $2, $3, $4, $5, $6::jsonb, $7, $8)
       ON CONFLICT (id) DO UPDATE SET kind = EXCLUDED.kind, name = EXCLUDED.name, description = EXCLUDED.description, price = EXCLUDED.price,
         payload = EXCLUDED.payload, active = EXCLUDED.active, sort = EXCLUDED.sort
       RETURNING id, kind, name, description, price, payload, active, sort`,
      [id, b.kind, name, (b.description ?? '').trim().slice(0, 200), b.price, JSON.stringify(payload), b.active !== false, b.sort ?? 0]
    )
    return { ...toItem(rows[0], []), active: rows[0].active === true, sort: Number(rows[0].sort) }
  }

  /** Nonaktifkan item (tidak dihapus supaya riwayat pembelian tetap utuh). */
  async adminDeactivate(id: string): Promise<boolean> {
    const { rowCount } = await this.pool.query('UPDATE shop_items SET active = false WHERE id = $1', [id])
    return (rowCount ?? 0) > 0
  }
}
