import type { Pool } from 'pg'

interface Announcement {
  id: number
  title: string
  body: string
  url: string | null
  /** epoch ms */
  createdAt: number
  /** epoch ms; null = tidak kedaluwarsa */
  expiresAt: number | null
}

interface NewAnnouncement {
  title: string
  body?: string
  url?: string | null
  /** ISO-8601; kosong = tidak kedaluwarsa */
  expiresAt?: string | null
}

const toAnnouncement = (r: Record<string, any>): Announcement => ({
  id: Number(r.id),
  title: String(r.title),
  body: String(r.body ?? ''),
  url: r.url ?? null,
  createdAt: r.created_at ? new Date(r.created_at).getTime() : 0,
  expiresAt: r.expires_at ? new Date(r.expires_at).getTime() : null
})

const COLS = 'id, title, body, url, created_at, expires_at'
const blank = (v?: string | null) => (v && v.trim() ? v.trim() : null)

/** Pengumuman untuk aplikasi. Tabel kecil, di-cache 20 detik. */
const ACTIVE_TTL_MS = 20_000

export class AnnouncementRepo {
  private readonly activeCache = new Map<number, { at: number; items: Announcement[] }>()

  constructor(private readonly pool: Pool) {}

  /** Yang aktif & belum kedaluwarsa, terbaru dulu (tab Informasi di aplikasi). */
  async active(limit = 5): Promise<Announcement[]> {
    const hit = this.activeCache.get(limit)
    if (hit && Date.now() - hit.at < ACTIVE_TTL_MS) return hit.items
    const { rows } = await this.pool.query(
      `SELECT ${COLS} FROM announcements
       WHERE active AND (expires_at IS NULL OR expires_at > now())
       ORDER BY created_at DESC, id DESC
       LIMIT $1`,
      [limit]
    )
    const items = rows.map(toAnnouncement)
    if (this.activeCache.size < 20) this.activeCache.set(limit, { at: Date.now(), items })
    return items
  }

  async create(a: NewAnnouncement): Promise<Announcement> {
    const { rows } = await this.pool.query(
      `INSERT INTO announcements (title, body, url, expires_at)
       VALUES ($1, $2, $3, $4)
       RETURNING ${COLS}`,
      [a.title.trim(), (a.body ?? '').trim(), blank(a.url), a.expiresAt ?? null]
    )
    this.activeCache.clear()
    return toAnnouncement(rows[0])
  }

  async remove(id: number): Promise<boolean> {
    const res = await this.pool.query('DELETE FROM announcements WHERE id = $1', [id])
    this.activeCache.clear()
    return (res.rowCount ?? 0) > 0
  }
}
