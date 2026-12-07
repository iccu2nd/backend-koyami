import { NotFoundError, UpstreamError } from '../core/errors.js'
import { cid, compact, isoDate, numOrNull, pathSegment, request, retry, sid, splitOnce } from '../core/util.js'
import type { ChapterContent, ProviderAdapter, SeriesDetail, SeriesStatus, SeriesSummary } from '../core/types.js'

const KEY = 'vyntex'
const BASE = 'https://komik.vyntex.my.id'
const UA =
  'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36'
const HEADERS = {
  'user-agent': UA,
  referer: `${BASE}/`,
  origin: BASE,
  accept: 'application/json, text/plain, */*'
}

type Raw = Record<string, any>

const ID_MONTH: Record<string, number> = {
  januari: 1,
  februari: 2,
  maret: 3,
  april: 4,
  mei: 5,
  juni: 6,
  juli: 7,
  agustus: 8,
  september: 9,
  oktober: 10,
  november: 11,
  desember: 12
}

/** "Desember 5, 2026" / "Juni 6, 2026" -> ISO date (midnight UTC) atau null. */
function parseIdDate(raw: unknown): string | null {
  const s = String(raw ?? '').trim()
  if (!s) return null
  const iso = isoDate(s)
  if (iso) return iso
  const m = s.match(/^([A-Za-z]+)\s+(\d{1,2}),?\s+(\d{4})$/)
  if (!m) return null
  const month = ID_MONTH[m[1].toLowerCase()]
  if (!month) return null
  const d = new Date(Date.UTC(Number(m[3]), month - 1, Number(m[2])))
  return Number.isNaN(d.getTime()) ? null : d.toISOString()
}

function extractSlug(input: unknown): string {
  const raw = String(input || '').trim()
  if (!raw) return ''
  if (raw.startsWith('http://') || raw.startsWith('https://')) {
    try {
      const u = new URL(raw)
      const parts = u.pathname.split('/').filter(Boolean)
      return decodeURIComponent(parts[parts.length - 1] || '')
    } catch {
      return raw
    }
  }
  return raw.replace(/^\/+|\/+$/g, '').split('/').pop() || ''
}

function chapterNumber(title: unknown, slug: unknown): string {
  const fromTitle = String(title ?? '').match(/(?:chapter|ch\.?|bab)\s*([0-9]+(?:\.[0-9]+)?)/i)?.[1]
  if (fromTitle) return fromTitle
  const fromSlug = String(slug ?? '').match(/(?:chapter|ch|bab)[-_]?([0-9]+(?:[.-][0-9]+)?)/i)?.[1]
  if (fromSlug) return fromSlug.replace('-', '.')
  return String(title || slug || '').trim() || '0'
}

function normalizeGenres(list: unknown, isAdult?: boolean): string[] {
  const out: string[] = []
  const seen = new Set<string>()
  const push = (name: string) => {
    const n = name.replace(/\s+/g, ' ').trim()
    if (!n || n.length > 40) return
    const key = n.toLowerCase()
    if (seen.has(key)) return
    seen.add(key)
    out.push(n)
  }
  if (Array.isArray(list)) {
    for (const g of list) {
      if (typeof g === 'string') push(g)
      else if (g && typeof g === 'object' && typeof (g as { name?: string }).name === 'string') push((g as { name: string }).name)
    }
  }
  // Sumber ini konten dewasa: pastikan genre Adult selalu ada agar filter 18+ / genre adult berfungsi.
  if (isAdult !== false) push('Adult')
  return out
}

function statusOf(raw: unknown): SeriesStatus | null {
  const v = String(raw ?? '').trim().toLowerCase()
  if (!v) return null
  if (/ongoing|berjalan|publishing|continues/.test(v)) return 'ongoing'
  if (/hiatus|tunda/.test(v)) return 'hiatus'
  if (/complete|selesai|end|tamat|finished/.test(v)) return 'completed'
  return null
}

async function api(path: string, params?: Record<string, string | number>): Promise<Raw> {
  const qs = params
    ? '?' +
      new URLSearchParams(
        Object.fromEntries(Object.entries(params).map(([k, v]) => [k, String(v)]))
      ).toString()
    : ''
  return retry(async () => {
    const res = await request(`${BASE}${path}${qs}`, { headers: HEADERS, timeoutMs: 20000 })
    const json: Raw = await res.json()
    if (json && typeof json === 'object' && (json.error || json.message) && !json.title && !json.results && !json.popular) {
      throw new UpstreamError(String(json.error || json.message))
    }
    return json
  })
}

function toSummary(m: Raw): SeriesSummary | null {
  const slug = extractSlug(m.slug || m.url || m.link || m.id)
  if (!slug || !m.title) return null
  const id = sid(KEY, slug)
  const latest = m.chapter || m.latestChapter || m.latest_chapter || null
  const latestNum = latest ? chapterNumber(latest, latest) : null
  return {
    id,
    provider: KEY,
    title: String(m.title).trim(),
    cover: String(m.image || m.cover || m.thumbnail || '').trim(),
    url: `${BASE}/komik/${encodeURIComponent(slug)}`,
    type: String(m.type || m.info?.Type || '').toLowerCase() || null,
    status: statusOf(m.status || m.info?.Status),
    genres: normalizeGenres(m.genres, m.isAdult !== false),
    rating: numOrNull(m.rating),
    chapterCount: null,
    latestChapter: latestNum,
    sources: [{ provider: KEY, id }]
  }
}

async function homePage(page: number): Promise<SeriesSummary[]> {
  const data = await api('/api/home', { page })
  const bags = [data.latest, data.popular, data.results, data.data]
  const items: SeriesSummary[] = []
  const seen = new Set<string>()
  for (const bag of bags) {
    if (!Array.isArray(bag)) continue
    for (const raw of bag) {
      const s = toSummary(raw as Raw)
      if (!s || seen.has(s.id)) continue
      seen.add(s.id)
      items.push(s)
    }
  }
  return items
}

async function searchPage(query: string, page: number): Promise<SeriesSummary[]> {
  // API search saat ini mengembalikan satu halaman; page>1 -> kosong.
  if (page > 1) return []
  const data = await api('/api/search', { q: query })
  const list = data.results || data.data || []
  return compact((Array.isArray(list) ? list : []).map(toSummary))
}

async function genrePage(slug: string, page: number): Promise<SeriesSummary[]> {
  const data = await api(`/api/genre/${pathSegment(slug)}`, { page })
  const list = data.results || data.data || []
  return compact((Array.isArray(list) ? list : []).map(toSummary))
}

export function createVyntex(): ProviderAdapter {
  return {
    key: KEY,
    name: 'Komik Vyntex',
    baseUrl: BASE,

    search: (q, { page }) => searchPage(String(q || '').trim(), page),
    latest: ({ page }) => homePage(page),
    catalog: ({ page }) => homePage(page),

    async listGenres() {
      // Genre utama sumber ini; Adult selalu di depan karena konten 18+.
      return ['Adult', 'Mature', 'Comedy', 'Romance', 'Drama', 'Harem', 'School Life', 'Manhwa', 'Manga', 'Seinen']
    },

    async detail(ref): Promise<SeriesDetail> {
      const slug = extractSlug(ref)
      if (!slug) throw new NotFoundError('Manga tidak ditemukan')
      const d = await api(`/api/comic/${pathSegment(slug)}`)
      if (!d?.title) throw new NotFoundError('Manga tidak ditemukan')

      const base = toSummary({ ...d, slug: d.slug || slug, url: d.url || `${BASE}/komik/${slug}` })
      if (!base) throw new NotFoundError('Manga tidak ditemukan')

      const chaptersRaw: Raw[] = Array.isArray(d.chapters) ? d.chapters : []
      const chapters = chaptersRaw
        .map(c => {
          const chSlug = extractSlug(c.slug || c.url || c.link || c.id)
          if (!chSlug) return null
          return {
            id: cid(KEY, `${slug}:${chSlug}`),
            number: chapterNumber(c.title || c.name || c.chapter, chSlug),
            title: String(c.title || c.name || '').trim(),
            date: parseIdDate(c.date || c.released_at || c.release_date)
          }
        })
        .filter((x): x is NonNullable<typeof x> => x != null)
        // API biasanya newest-first; jaga urutan descending by number bila mungkin
        .sort((a, b) => (parseFloat(b.number) || 0) - (parseFloat(a.number) || 0))

      const info = (d.info && typeof d.info === 'object' ? d.info : {}) as Raw
      return {
        ...base,
        genres: normalizeGenres(d.genres, d.isAdult !== false),
        type: base.type || String(info.Type || '').toLowerCase() || null,
        status: base.status || statusOf(info.Status),
        synopsis: String(d.synopsis || d.description || '').trim(),
        author: String(info.Author || d.author || '').trim(),
        artist: String(info.Artist || d.artist || '').trim(),
        year: numOrNull(info.Released || d.year),
        chapterCount: chapters.length,
        latestChapter: base.latestChapter ?? chapters[0]?.number ?? null,
        chapters
      }
    },

    async chapter(ref): Promise<ChapterContent> {
      // ref = "comicSlug:chapterSlug" (sama seperti Kiryuu)
      const [comic, ch] = splitOnce(ref)
      if (!comic || !ch) throw new NotFoundError('Chapter tidak ditemukan')

      let data: Raw
      try {
        data = await api(`/api/chapter/${pathSegment(comic)}/${pathSegment(ch)}`)
      } catch {
        data = await api(`/api/chapter-fallback/${pathSegment(comic)}/${pathSegment(ch)}`)
      }

      const images: string[] = Array.isArray(data.images)
        ? data.images.map(String).filter(u => /^https?:\/\//i.test(u))
        : Array.isArray(data.pages)
          ? data.pages.map((p: Raw) => String(p?.url || p?.src || p || '')).filter(u => /^https?:\/\//i.test(u))
          : []
      if (!images.length) throw new UpstreamError('gambar chapter tidak ditemukan')

      const toId = (raw: unknown): string | null => {
        const s = extractSlug(raw)
        if (!s) return null
        // prev/next bisa berupa slug chapter saja atau path
        if (s.includes(':')) return cid(KEY, s)
        return cid(KEY, `${comic}:${s}`)
      }

      return {
        id: cid(KEY, `${comic}:${ch}`),
        seriesId: sid(KEY, comic),
        number: chapterNumber(data.title, ch),
        images,
        prev: toId(data.prev),
        next: toId(data.next),
        imageHeaders: this.imageHeaders()
      }
    },

    imageHeaders: () => ({
      'user-agent': UA,
      referer: `${BASE}/`,
      origin: BASE,
      accept: 'image/avif,image/webp,image/apng,image/*,*/*;q=0.8'
    })
  }
}
