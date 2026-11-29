import type { Pool } from 'pg'

/** Tempat sebuah komentar ditulis (seri / chapter). Diisi server supaya app tidak perlu request detail seri/chapter satu per baris. */
export interface CommentOrigin {
  seriesId: string
  title: string
  cover: string
  provider: string
  chapterId?: string
  chapterNumber?: string
}

/**
 * `target` ("s:<provider>:<ref>" / "c:<provider>:<ref chapter>") -> judul, cover, nomor chapter dari PostgreSQL lokal.
 * Dua query untuk seluruh halaman (bukan satu per baris). Target yang tidak ada di DB tidak disertakan;
 * app lalu mengambilnya sendiri sekali dan menyimpannya.
 */
export async function originsFor(pool: Pick<Pool, 'query'>, targets: string[]): Promise<Map<string, CommentOrigin>> {
  const out = new Map<string, CommentOrigin>()
  const sp: string[] = []
  const sr: string[] = []
  const cp: string[] = []
  const cr: string[] = []
  for (const t of new Set(targets)) {
    const kind = t[0]
    const rest = t.slice(2)
    const i = rest.indexOf(':')
    if (i < 1) continue
    const provider = rest.slice(0, i)
    const ref = rest.slice(i + 1)
    if (kind === 's') { sp.push(provider); sr.push(ref) }
    else if (kind === 'c') { cp.push(provider); cr.push(ref) }
  }
  try {
    if (sp.length) {
      const { rows } = await pool.query(
        `SELECT s.provider, s.ref, s.title, s.cover FROM series s
          JOIN unnest($1::text[], $2::text[]) AS q(provider, ref) ON q.provider = s.provider AND q.ref = s.ref`,
        [sp, sr]
      )
      for (const r of rows) out.set(`s:${r.provider}:${r.ref}`, { seriesId: `${r.provider}:${r.ref}`, title: r.title, cover: r.cover ?? '', provider: r.provider })
    }
    if (cp.length) {
      const { rows } = await pool.query(
        `SELECT s.provider, s.ref AS sref, s.title, s.cover, c.ref AS cref, c.number_text FROM chapters c
          JOIN series s ON s.id = c.series_id
          JOIN unnest($1::text[], $2::text[]) AS q(provider, ref) ON q.provider = s.provider AND q.ref = c.ref`,
        [cp, cr]
      )
      for (const r of rows) {
        out.set(`c:${r.provider}:${r.cref}`, {
          seriesId: `${r.provider}:${r.sref}`, title: r.title, cover: r.cover ?? '', provider: r.provider,
          chapterId: `${r.provider}:${r.cref}`, chapterNumber: r.number_text
        })
      }
    }
  } catch {
    /* hanya pelengkap tampilan: gagal = app mencari sendiri */
  }
  return out
}
