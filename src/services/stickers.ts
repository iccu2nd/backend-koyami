import type { Pool } from 'pg'
import { AppError, NotFoundError, ValidationError } from '../core/errors.js'

export const MAX_STICKERS = 500
export const MAX_STICKER_URL = 500

export interface StickerItem {
  id: number
  url: string
}

/**
 * Validasi URL stiker (ditambah admin): hanya https, tanpa kredensial, host publik berbentuk domain
 * (bukan localhost / alamat IP / .local). Server TIDAK mengunduh gambarnya: yang disimpan hanya teks URL.
 */
export function cleanStickerUrl(raw: unknown): string {
  const s = String(raw ?? '').trim()
  // eslint-disable-next-line no-control-regex
  if (!s || /[\s\u0000-\u001f\u007f]/.test(s)) throw new ValidationError('URL stiker tidak valid')
  if (s.length > MAX_STICKER_URL) throw new ValidationError(`URL stiker terlalu panjang (maks. ${MAX_STICKER_URL} karakter)`)
  let u: URL
  try {
    u = new URL(s)
  } catch {
    throw new ValidationError('URL stiker tidak valid')
  }
  if (u.protocol !== 'https:') throw new ValidationError('URL stiker harus diawali https://')
  if (u.username || u.password) throw new ValidationError('URL stiker tidak boleh memuat kredensial')
  const host = u.hostname.toLowerCase()
  const isIp = /^\d{1,3}(\.\d{1,3}){3}$/.test(host) || host.startsWith('[')
  if (isIp || !host.includes('.') || /(^|\.)(localhost|local|internal|lan|home)$/.test(host)) throw new ValidationError('Host URL stiker tidak valid')
  const href = u.href
  if (href.length > MAX_STICKER_URL) throw new ValidationError(`URL stiker terlalu panjang (maks. ${MAX_STICKER_URL} karakter)`)
  return href
}

/** Katalog stiker: baca publik (ringan, di-cache singkat), tambah/hapus khusus admin (route yang menjaga). */
export class StickerService {
  private cache: { at: number; items: StickerItem[] } | null = null
  constructor(private readonly pool: Pool, private readonly ttlMs = 30_000) {}

  private bust() {
    this.cache = null
  }

  /** Terbaru dulu. */
  async list(): Promise<StickerItem[]> {
    const now = Date.now()
    if (this.cache && now - this.cache.at < this.ttlMs) return this.cache.items
    const { rows } = await this.pool.query(`SELECT id, url FROM stickers ORDER BY id DESC LIMIT ${MAX_STICKERS}`)
    const items = rows.map((r: any) => ({ id: Number(r.id), url: String(r.url) }))
    this.cache = { at: now, items }
    return items
  }

  async add(adminId: number, url: unknown): Promise<StickerItem> {
    const clean = cleanStickerUrl(url)
    const n = Number((await this.pool.query('SELECT count(*)::int AS n FROM stickers')).rows[0]?.n ?? 0)
    if (n >= MAX_STICKERS) throw new AppError(409, 'LIMIT', `Katalog penuh (maks. ${MAX_STICKERS} stiker)`)
    const { rows } = await this.pool.query('INSERT INTO stickers (url, created_by) VALUES ($1, $2) ON CONFLICT (url) DO NOTHING RETURNING id, url', [clean, adminId])
    if (!rows[0]) throw new AppError(409, 'DUPLICATE', 'Stiker dengan URL itu sudah ada')
    this.bust()
    return { id: Number(rows[0].id), url: String(rows[0].url) }
  }

  async remove(id: number): Promise<void> {
    const { rowCount } = await this.pool.query('DELETE FROM stickers WHERE id = $1', [id])
    if (!rowCount) throw new NotFoundError('Stiker tidak ditemukan')
    this.bust()
  }
}
