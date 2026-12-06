import type { Pool } from 'pg'

export interface AppPopup {
  id: number
  title: string
  body: string
  imageUrl: string | null
  buttonText: string | null
  buttonUrl: string | null
  /** true = tampil tiap aplikasi dibuka; false = sekali per perangkat */
  repeat: boolean
  /** epoch ms */
  createdAt: number
  /** epoch ms; null = tidak kedaluwarsa */
  expiresAt: number | null
}

export interface NewAppPopup {
  title: string
  body?: string
  imageUrl?: string | null
  buttonText?: string | null
  buttonUrl?: string | null
  repeat?: boolean
  /** ISO-8601; kosong = tidak kedaluwarsa */
  expiresAt?: string | null
}

const COLS = 'id, title, body, image_url, button_text, button_url, repeat, created_at, expires_at'
const blank = (v?: string | null) => (v && v.trim() ? v.trim() : null)

const toPopup = (r: Record<string, any>): AppPopup => ({
  id: Number(r.id),
  title: String(r.title),
  body: String(r.body ?? ''),
  imageUrl: r.image_url ?? null,
  buttonText: r.button_text ?? null,
  buttonUrl: r.button_url ?? null,
  repeat: Boolean(r.repeat),
  createdAt: r.created_at ? new Date(r.created_at).getTime() : 0,
  expiresAt: r.expires_at ? new Date(r.expires_at).getTime() : null
})

/** Popup saat aplikasi dibuka. Tabel kecil, langsung ke PostgreSQL tanpa cache. */
export class PopupRepo {
  constructor(private readonly pool: Pool) {}

  /** Yang aktif & belum kedaluwarsa, terbaru dulu. */
  async active(limit = 5): Promise<AppPopup[]> {
    const { rows } = await this.pool.query(
      `SELECT ${COLS} FROM app_popups
       WHERE active AND (expires_at IS NULL OR expires_at > now())
       ORDER BY created_at DESC, id DESC
       LIMIT $1`,
      [limit]
    )
    return rows.map(toPopup)
  }

  async create(p: NewAppPopup): Promise<AppPopup> {
    const { rows } = await this.pool.query(
      `INSERT INTO app_popups (title, body, image_url, button_text, button_url, repeat, expires_at)
       VALUES ($1, $2, $3, $4, $5, $6, $7)
       RETURNING ${COLS}`,
      [p.title.trim(), (p.body ?? '').trim(), blank(p.imageUrl), blank(p.buttonText), blank(p.buttonUrl), p.repeat ?? false, p.expiresAt ?? null]
    )
    return toPopup(rows[0])
  }

  async remove(id: number): Promise<boolean> {
    const res = await this.pool.query('DELETE FROM app_popups WHERE id = $1', [id])
    return (res.rowCount ?? 0) > 0
  }
}
