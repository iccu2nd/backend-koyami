import type { Pool } from 'pg'
import { AppError, NotFoundError } from '../core/errors.js'
import { memo } from '../core/util.js'
import { isPremiumSql } from '../core/premium.js'
import { rejectReason } from './filter.js'
import { imageHeaders, source as kanzenin, type AdultSource, type Detail } from './kanzenin.js'

const sid = (slug: string) => `kanzenin:${slug}`
const notFound = () => new NotFoundError('Route not found')

export class AdultService {
  private readonly detailOf: (slug: string) => Promise<Detail>
  private readonly blocked: ReadonlySet<string>

  constructor(private readonly pool: Pool, private readonly src: AdultSource = kanzenin, blockedSlugs: string[] = []) {
    this.detailOf = memo(slug => src.detail(slug), 6 * 3600_000, 1000)
    this.blocked = new Set(blockedSlugs)
  }

  async settings(userId: number): Promise<{ premium: boolean; show: boolean; confirmed: boolean }> {
    const { rows } = await this.pool.query(
      `SELECT ${isPremiumSql()} AS premium, adult_show AS show, adult_confirmed_at IS NOT NULL AS confirmed FROM users WHERE id = $1`,
      [userId]
    )
    const r = rows[0]
    return { premium: r?.premium === true, show: r?.show === true, confirmed: r?.confirmed === true }
  }

  async setShow(userId: number, show: boolean, confirmAdult: boolean) {
    const s = await this.settings(userId)
    if (!s.premium) throw new AppError(403, 'PREMIUM_REQUIRED', 'Fitur ini khusus Koyami Premium')
    if (show && !s.confirmed && !confirmAdult) throw new AppError(403, 'AGE_CONFIRM_REQUIRED', 'Konfirmasi bahwa kamu berusia 18 tahun ke atas')
    await this.pool.query(
      `UPDATE users SET adult_show = $2::boolean,
         adult_confirmed_at = CASE WHEN $3::boolean THEN COALESCE(adult_confirmed_at, now()) ELSE adult_confirmed_at END
       WHERE id = $1`,
      [userId, show, show && confirmAdult]
    )
    return this.settings(userId)
  }

  /** Dicek di setiap request: premium habis atau toggle mati = langsung 404. */
  async assertAccess(userId: number): Promise<void> {
    const s = await this.settings(userId)
    if (!s.premium || !s.show || !s.confirmed) throw notFound()
  }

  private async allowed(slug: string): Promise<Detail> {
    const d = await this.detailOf(slug)
    if (rejectReason(d, this.blocked)) throw notFound()
    return d
  }

  async list(page: number, q?: string) {
    const cards = await this.src.list({ page, q })
    const ok: (Detail | null)[] = new Array(cards.length).fill(null)
    let next = 0
    await Promise.all(
      Array.from({ length: Math.min(5, cards.length) }, async () => {
        while (next < cards.length) {
          const i = next++
          ok[i] = await this.allowed(cards[i]!.slug).catch(() => null)
        }
      })
    )
    return cards.flatMap((c, i) => (ok[i] ? [{ id: sid(c.slug), title: c.title, cover: c.cover, provider: 'kanzenin' }] : []))
  }

  async detail(slug: string) {
    const d = await this.allowed(slug)
    return {
      id: sid(d.slug),
      provider: 'kanzenin',
      title: d.title,
      cover: d.cover,
      synopsis: d.synopsis,
      genres: d.genres,
      type: d.type?.toLowerCase() ?? null,
      chapters: d.chapters
    }
  }

  /** Chapter hanya bisa dibuka lewat seri induknya, supaya filter tidak bisa dilewati. */
  async chapter(slug: string, chapterId: string) {
    const d = await this.allowed(slug)
    const i = d.chapters.findIndex(c => c.id === chapterId)
    if (i < 0) throw notFound()
    return {
      id: chapterId,
      seriesId: sid(slug),
      number: d.chapters[i]!.number,
      images: await this.src.images(chapterId),
      prev: d.chapters[i + 1]?.id ?? null,
      next: d.chapters[i - 1]?.id ?? null,
      imageHeaders: imageHeaders()
    }
  }
}
