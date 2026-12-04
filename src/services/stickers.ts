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

const MAX_STICKER_BYTES = 3 * 1024 * 1024

/**
 * Pastikan URL benar-benar gambar yang bisa dimuat TANPA Referer/cookie, persis seperti yang dilakukan app pembaca.
 * Penyebab stiker "kelihatan di sebagian user saja": link halaman (bukan file gambar), hotlink-protection (403 tanpa Referer),
 * link bertanda tangan yang kedaluwarsa (Discord `?ex=&hm=`), atau file terlalu besar. Tidak ada yang disimpan di server.
 */
export async function verifyStickerImage(url: string, fetchFn: typeof fetch = fetch): Promise<void> {
  const u = new URL(url)
  if (/(^|\.)discord(app)?\.(com|net)$/.test(u.hostname) && (u.searchParams.has('ex') || u.searchParams.has('hm') || u.searchParams.has('is')))
    throw new ValidationError('Link Discord bertanda tangan akan kedaluwarsa; pakai link gambar permanen (mis. Tenor/Giphy/hosting sendiri)')
  let res: Response
  try {
    res = await fetchFn(url, {
      headers: { 'user-agent': 'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126 Mobile Safari/537.36', accept: 'image/*,*/*;q=0.5', range: 'bytes=0-0' },
      redirect: 'follow',
      signal: AbortSignal.timeout(7000)
    })
  } catch {
    throw new ValidationError('Gambar stiker tidak bisa diakses (timeout / host tidak merespons)')
  }
  await res.body?.cancel().catch(() => {})
  if (res.status !== 200 && res.status !== 206) throw new ValidationError(`Gambar stiker ditolak host (HTTP ${res.status}); kemungkinan hotlink dilarang atau link mati`)
  const type = (res.headers.get('content-type') ?? '').toLowerCase()
  if (!type.startsWith('image/')) throw new ValidationError('URL itu bukan file gambar langsung (content-type bukan image/*); pakai link langsung ke .png/.webp/.gif')
  if (type.includes('svg')) throw new ValidationError('SVG tidak didukung untuk stiker; pakai png/webp/gif')
  const total = Number(res.headers.get('content-range')?.match(/\/(\d+)$/)?.[1] ?? res.headers.get('content-length') ?? 0)
  if (total > MAX_STICKER_BYTES) throw new ValidationError(`Gambar stiker terlalu besar (${(total / 1048576).toFixed(1)} MB, maks. 3 MB)`)
}

/** Katalog stiker: baca publik (ringan, di-cache singkat), tambah/hapus khusus admin (route yang menjaga). */
export class StickerService {
  private cache: { at: number; items: StickerItem[] } | null = null
  constructor(
    private readonly pool: Pool,
    private readonly ttlMs = 30_000,
    private readonly verify: (url: string) => Promise<void> = verifyStickerImage
  ) {}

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
    await this.verify(clean)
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

  /** Periksa semua stiker di katalog; kembalikan yang rusak (untuk dibersihkan admin). Komentar lama menyimpan salinan URL sendiri. */
  async check(): Promise<{ total: number; broken: { id: number; url: string; reason: string }[] }> {
    const items = await this.list()
    const broken: { id: number; url: string; reason: string }[] = []
    for (let i = 0; i < items.length; i += 8) {
      await Promise.all(
        items.slice(i, i + 8).map(it =>
          this.verify(it.url).catch((e: Error) => {
            broken.push({ id: it.id, url: it.url, reason: e.message })
          })
        )
      )
    }
    return { total: items.length, broken: broken.sort((a, b) => b.id - a.id) }
  }
}
