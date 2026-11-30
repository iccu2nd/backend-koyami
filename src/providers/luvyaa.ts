import { NotFoundError, UpstreamError } from '../core/errors.js'
import { cid, memo, numOrNull, pathSegment, sid, slugify, splitOnce } from '../core/util.js'
import type { BrowseOptions, ChapterContent, ChapterSummary, ProviderAdapter, SeriesDetail, SeriesStatus, SeriesSummary } from '../core/types.js'
import { CfSession } from './cf.js'

const KEY = 'luvyaa'
// Luvyaa memakai tema WordPress "MangaReader" dan sering pindah subdomain (v6, v7, ...); ubah lewat env LUVYAA_BASE.
const BASE = (process.env.LUVYAA_BASE || 'https://v6.luvyaa.co').replace(/\/+$/, '')
const UA = process.env.LUVYAA_UA || 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36'

/**
 * Situs ini dijaga tantangan Cloudflare. Cara melewatinya (lihat README):
 *  - LUVYAA_SOLVER_URL = alamat FlareSolverr (browser sungguhan, dibuka SEKALI lalu cookie dipakai ulang), atau
 *  - LUVYAA_COOKIE (`cf_clearance=...`) + LUVYAA_UA dari browser (sering gagal di server karena cookie terikat IP).
 */
export const session = new CfSession({
  base: BASE,
  label: 'Luvyaa',
  envPrefix: 'LUVYAA',
  ua: UA,
  cookie: process.env.LUVYAA_COOKIE || '',
  solverUrl: process.env.LUVYAA_SOLVER_URL || process.env.CF_SOLVER_URL || '',
  timeoutMs: 12_000,
  solverTimeoutMs: Number(process.env.LUVYAA_SOLVER_TIMEOUT_MS) || 45_000
})

// ---- util parsing ----
const decode = (s: string) =>
  s
    .replace(/&#0*(\d+);/g, (_, n) => String.fromCodePoint(Number(n)))
    .replace(/&#x([0-9a-f]+);/gi, (_, h) => String.fromCodePoint(parseInt(h, 16)))
    .replace(/&hellip;/g, '...')
    .replace(/&nbsp;/g, ' ')
    .replace(/&apos;/g, "'")
    .replace(/&quot;/g, '"')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&amp;/g, '&')
const text = (s: unknown) => decode(String(s ?? '').replace(/<[^>]+>/g, ' ')).replace(/\s+/g, ' ').trim()
const attr = (tag: string, name: string) => tag.match(new RegExp(`\\s${name}\\s*=\\s*(?:"([^"]*)"|'([^']*)')`, 'i'))?.slice(1).find(v => v !== undefined)
const byNumber = (a: { number: string }, b: { number: string }) => (parseFloat(b.number) || 0) - (parseFloat(a.number) || 0)

const abs = (href?: string | null): string => {
  if (!href) return ''
  const h = decode(href).trim()
  if (!h || /^(data|blob|javascript):/i.test(h) || h === '#' || h.startsWith('#')) return ''
  try {
    return new URL(h.startsWith('//') ? `https:${h}` : h, BASE + '/').toString()
  } catch {
    return ''
  }
}

const NOT_IMG = /gravatar\.com|\/avatar|logo|favicon|\/icons?\/|emoji|spinner|loading|placeholder|blank\.|(?:^|[/_.-])ads?[/_.-]|\.svg(?:[?#]|$)|\.gif(?:[?#]|$)|\/wp-content\/(?:plugins|themes)\//i

/** `data-src` dulu (lazy-load), baru `src`; placeholder data: dibuang. */
function imgUrl(tag: string): string {
  const srcset = attr(tag, 'srcset')?.split(',')[0]?.trim().split(/\s+/)[0]
  for (const c of [attr(tag, 'data-src'), attr(tag, 'data-lazy-src'), attr(tag, 'data-original'), attr(tag, 'src'), srcset]) {
    const u = abs(c)
    if (u && !NOT_IMG.test(u)) return u
  }
  return ''
}

const MONTHS: Record<string, number> = {
  january: 1, jan: 1, januari: 1, february: 2, feb: 2, februari: 2, march: 3, mar: 3, maret: 3, april: 4, apr: 4, may: 5, mei: 5, june: 6, jun: 6, juni: 6,
  july: 7, jul: 7, juli: 7, august: 8, aug: 8, agu: 8, agustus: 8, september: 9, sep: 9, sept: 9, october: 10, oct: 10, okt: 10, oktober: 10,
  november: 11, nov: 11, nop: 11, december: 12, dec: 12, des: 12, desember: 12
}
const UNIT_MS: Record<string, number> = { detik: 1e3, second: 1e3, menit: 6e4, minute: 6e4, jam: 36e5, hour: 36e5, hari: 864e5, day: 864e5, minggu: 6048e5, week: 6048e5, bulan: 2592e6, month: 2592e6, tahun: 31536e6, year: 31536e6 }

function utc(y: number, m: number, d: number): string | null {
  if (m < 1 || m > 12 || d < 1 || d > 31 || y < 1990) return null
  const t = Date.UTC(y, m - 1, d)
  return Number.isNaN(t) ? null : new Date(t).toISOString()
}

/** Format situs: "13/11/2026" (dd/mm/yyyy); juga "November 13, 2026", "13 Nov 2026", ISO, dan "2 hari lalu". Tanggal di masa depan dianggap tidak valid. */
export function parseDate(raw: string, now = Date.now()): string | null {
  const s = raw.trim()
  if (!s) return null
  let out: string | null = null
  let m = s.match(/^(\d{1,2})[/.-](\d{1,2})[/.-](\d{4})$/)
  if (m) {
    let d = +m[1], mo = +m[2]
    if (mo > 12 && d <= 12) [d, mo] = [mo, d] // mm/dd/yyyy
    out = utc(+m[3], mo, d)
  } else if ((m = s.match(/^(\d{4})-(\d{2})-(\d{2})(?:[T ]([\d:.]+)Z?)?/))) {
    out = Number.isNaN(Date.parse(s)) ? utc(+m[1], +m[2], +m[3]) : new Date(Date.parse(s.includes('T') || !m[4] ? s : s.replace(' ', 'T') + 'Z')).toISOString()
  } else if ((m = s.match(/^([A-Za-z]{3,9})\.?\s+(\d{1,2}),?\s+(\d{4})$/))) {
    out = utc(+m[3], MONTHS[m[1].toLowerCase()] ?? 0, +m[2])
  } else if ((m = s.match(/^(\d{1,2})\s+([A-Za-z]{3,9})\.?\s+(\d{4})$/))) {
    out = utc(+m[3], MONTHS[m[2].toLowerCase()] ?? 0, +m[1])
  } else if ((m = s.toLowerCase().match(/(?:(\d+)|\b(?:an?|se)\b)\s*(detik|second|menit|minute|jam|hour|hari|day|minggu|week|bulan|month|tahun|year)s?\s*(?:ago|lalu)/))) {
    const ms = UNIT_MS[m[2]] * (m[1] ? parseInt(m[1], 10) : 1)
    const at = now - ms
    out = new Date(ms >= 864e5 ? Math.floor(at / 864e5) * 864e5 : at).toISOString()
  } else if (/baru saja|just now/i.test(s)) out = new Date(now).toISOString()
  return out && Date.parse(out) <= now + 864e5 ? out : null
}

function statusOf(s: unknown): SeriesStatus | null {
  const v = String(s ?? '').toLowerCase()
  if (/hiatus/.test(v)) return 'hiatus'
  if (/complete|tamat|selesai|end\b/.test(v)) return 'completed'
  if (/ongoing|on going|berjalan/.test(v)) return 'ongoing'
  return null
}

// ---- rute: seri = /<slug>/ (atau /manga/<slug>/), chapter = /<slug>-chapter-<n>/ ----
const RESERVED = new Set(['manga', 'genres', 'genre', 'page', 'wp-content', 'wp-admin', 'wp-json', 'wp-login.php', 'author', 'tag', 'category', 'bookmark', 'list-mode', 'az-list', 'search', 'login', 'register', 'feed', 'comments', 'privacy-policy', 'dmca', 'contact', 'terms', 'about'])
const CHAPTER_SLUG = /(?:^|-)(?:chapter|ch)[-_]?\d/i

function segments(href: string): string[] | null {
  let u: URL
  try {
    u = new URL(href)
  } catch {
    return null
  }
  if (u.origin !== new URL(BASE).origin) return null
  return u.pathname.split('/').filter(Boolean).map(s => {
    try {
      return decodeURIComponent(s)
    } catch {
      return s
    }
  })
}

/** Slug seri dari URL halaman seri; null bila bukan halaman seri (chapter, genre, halaman statis). */
function seriesSlug(href: string): string | null {
  const p = segments(href)
  if (!p) return null
  const s = p.length === 1 ? p[0] : p.length === 2 && p[0] === 'manga' ? p[1] : ''
  if (!s || RESERVED.has(s.toLowerCase()) || CHAPTER_SLUG.test(s) || /^\d+$/.test(s)) return null
  return s
}

/** Slug chapter dari URL chapter (segmen terakhir yang berpola `...-chapter-N`). */
function chapterSlug(href: string): string | null {
  const p = segments(href)
  const s = p?.length === 1 ? p[0] : p?.length === 2 && p[0] === 'manga' ? p[1] : ''
  return s && CHAPTER_SLUG.test(s) ? s : null
}

/** `solo-spell-caster-chapter-32` -> "32", `...-chapter-12-5` -> "12.5". */
function numberOf(chSlug: string, series?: string): string {
  const rest = series && chSlug.startsWith(series) ? chSlug.slice(series.length) : chSlug
  const m = rest.match(/(?:chapter|ch)[-_]?(\d+(?:[-.]\d+)?)/i)
  return (m?.[1] ?? '').replace('-', '.')
}

// ---- kartu seri (div.bs > div.bsx) ----
interface Card {
  slug: string
  url: string
  title: string
  cover: string
  type: string
  status: string
  latest: string | null
  rating: number | null
}

function parseCards(html: string): Card[] {
  const starts = [...html.matchAll(/<div\b[^>]*class=["'][^"']*\bbs\b[^"']*["'][^>]*>/gi)].map(m => m.index!)
  const out = new Map<string, Card>()
  starts.forEach((at, i) => {
    const block = html.slice(at, Math.min(starts[i + 1] ?? at + 5000, at + 5000))
    const a = block.match(/<a\b[^>]*href\s*=\s*["'][^"']+["'][^>]*>/i)?.[0]
    const url = abs(a && attr(a, 'href'))
    const slug = url && seriesSlug(url)
    if (!slug || out.has(slug)) return
    const img = block.match(/<img\b[^>]*>/i)?.[0]
    const title =
      text(block.match(/<div\b[^>]*class=["'][^"']*\btt\b[^"']*["'][^>]*>([\s\S]*?)<\/div>/i)?.[1]) ||
      text(a && attr(a, 'title')) ||
      text(block.match(/<h[2-5][^>]*>([\s\S]*?)<\/h[2-5]>/i)?.[1]) ||
      text(img && attr(img, 'alt'))
    if (!title) return
    const typed = block.match(/<(?:span|div|i)\b[^>]*class=["'][^"']*\btype\b[^"']*["'][^>]*>([\s\S]*?)<\/(?:span|div|i)>/i)?.[1]
    const status = block.match(/<(?:span|div)\b[^>]*class=["'][^"']*\bstatus\b[^"']*["'][^>]*>([\s\S]*?)<\/(?:span|div)>/i)?.[1]
    const epx = text(block.match(/<div\b[^>]*class=["'][^"']*\bepxs\b[^"']*["'][^>]*>([\s\S]*?)<\/div>/i)?.[1])
    const score = numOrNull(text(block.match(/<div\b[^>]*class=["'][^"']*\bnumscore\b[^"']*["'][^>]*>([\s\S]*?)<\/div>/i)?.[1]).replace(',', '.'))
    out.set(slug, {
      slug,
      url,
      title,
      cover: img ? imgUrl(img) : '',
      type: text(typed).toLowerCase(),
      status: text(status),
      latest: epx.match(/(\d+(?:\.\d+)?)/)?.[1] ?? null,
      rating: score != null && score > 0 && score <= 10 ? score : null
    })
  })
  return [...out.values()]
}

function toSummary(c: Card): SeriesSummary {
  const id = sid(KEY, c.slug)
  return {
    id,
    provider: KEY,
    title: c.title,
    cover: c.cover,
    url: c.url,
    type: c.type || null,
    status: statusOf(c.status),
    genres: [],
    rating: c.rating,
    chapterCount: null,
    latestChapter: c.latest,
    sources: [{ provider: KEY, id }]
  }
}

// ---- daftar / pencarian / filter ----
/** Nilai `order` di filter situs: update, latest (baru ditambah), popular, title, titlereverse. */
const ORDER = { latest: 'update', popular: 'popular', rating: 'popular', az: 'title' } as const
const SITE_TYPES = ['manga', 'manhwa', 'manhua', 'comic', 'novel']
const SITE_STATUS: Record<string, string> = { ongoing: 'ongoing', completed: 'completed', hiatus: 'hiatus' }

interface ListQuery {
  page?: number
  order?: string
  genre?: string[]
  status?: string
  type?: string
  q?: string
}

/** `/manga/` dengan filter (`/manga/page/N/?genre[]=..&status=..&type=..&order=..`), sama seperti form filter situs. */
function listPath(o: ListQuery): string {
  const p = new URLSearchParams()
  if (o.q) p.set('s', o.q)
  for (const g of o.genre ?? []) p.append('genre[]', g)
  if (o.status) p.set('status', o.status)
  if (o.type) p.set('type', o.type)
  if (o.order) p.set('order', o.order)
  const q = p.toString()
  return `/manga/${o.page && o.page > 1 ? `page/${o.page}/` : ''}${q ? `?${q}` : ''}`
}

/** Halaman di luar jangkauan (404) = daftar habis, bukan error. */
async function list(o: ListQuery): Promise<SeriesSummary[]> {
  try {
    return parseCards(await session.html(listPath(o))).map(toSummary)
  } catch (e) {
    if (e instanceof NotFoundError && (o.page ?? 1) > 1) return []
    throw e
  }
}

async function search(q: string, page: number): Promise<SeriesSummary[]> {
  try {
    return parseCards(await session.html(`${page > 1 ? `/page/${page}` : ''}/?${new URLSearchParams({ s: q })}`)).map(toSummary)
  } catch (e) {
    if (e instanceof NotFoundError && page > 1) return []
    throw e
  }
}

/** Genre situs dari form filter `/manga/` (checkbox `genre[]`): slug unified -> nilai & nama situs. Di-memo 1 jam. */
const siteGenres = memo(async () => {
  const html = await session.html('/manga/')
  const map = new Map<string, { slug: string; name: string }>()
  const add = (value: string, name: string) => {
    if (!value || !name) return
    map.set(slugify(name) || value, { slug: value, name })
    map.set(value, { slug: value, name })
  }
  for (const m of html.matchAll(/<input\b([^>]*)>\s*<label\b[^>]*>([\s\S]*?)<\/label>/gi)) {
    if (!/name\s*=\s*["']genre\[\]["']/i.test(m[1])) continue
    add(attr(m[1], 'value') ?? '', text(m[2]))
  }
  if (!map.size) {
    for (const m of html.matchAll(/<a\b([^>]*)>([\s\S]*?)<\/a>/gi)) {
      const slug = attr(m[1], 'href')?.match(/\/genres?\/([^/?#]+)\/?$/i)?.[1]
      if (slug) add(decodeURIComponent(slug), text(m[2]))
    }
  }
  return map
}, 3_600_000, 1)

async function browse(o: BrowseOptions): Promise<SeriesSummary[]> {
  let genre: { slug: string; name: string } | undefined
  if (o.genre) {
    genre = (await siteGenres('').catch(() => undefined))?.get(o.genre)
    if (!genre) return [] // genre ini tidak dikenal Luvyaa
  }
  const type = o.type && SITE_TYPES.includes(o.type.toLowerCase()) ? o.type.toLowerCase() : ''
  const status = o.status ? SITE_STATUS[o.status] : undefined
  const rows = await list({ page: o.page, order: ORDER[o.sort] ?? 'update', genre: genre ? [genre.slug] : [], status, type, q: o.q })
  return rows.map(r => ({ ...r, type: type || r.type, status: statusOf(o.status) ?? r.status, genres: genre ? [genre.name] : r.genres }))
}

// ---- detail ----
function paragraphs(html: string): string {
  return decode(html.replace(/<\/(?:p|div|li)>|<br\s*\/?>/gi, '\n').replace(/<[^>]+>/g, ' '))
    .split('\n')
    .map(l => l.replace(/\s+/g, ' ').trim())
    .filter(Boolean)
    .join('\n')
}

/** Pasangan label/nilai dari `.imptdt` (Status/Type) dan `.fmed` (Author/Artist/Released/...). */
function infoOf(html: string): Map<string, string> {
  const info = new Map<string, string>()
  for (const m of html.matchAll(/<div\b[^>]*class=["'][^"']*\bfmed\b[^"']*["'][^>]*>\s*<b[^>]*>([\s\S]*?)<\/b>\s*<span[^>]*>([\s\S]*?)<\/span>/gi)) {
    const k = text(m[1]).toLowerCase().replace(/\s*:\s*$/, '')
    const v = text(m[2])
    if (k && v && v !== '-' && !info.has(k)) info.set(k, v)
  }
  for (const m of html.matchAll(/<div\b[^>]*class=["'][^"']*\bimptdt\b[^"']*["'][^>]*>([\s\S]*?)<\/div>/gi)) {
    const t = text(m[1]).match(/^(status|type|tipe|released|rilis)\b\s*:?\s*(.+)$/i)
    if (t && !info.has(t[1].toLowerCase())) info.set(t[1].toLowerCase(), t[2].trim())
  }
  return info
}

function parseChapters(html: string, series: string): (ChapterSummary & { chapter: string })[] {
  const found = new Map<string, { number: string; title: string; date: string | null }>()
  const add = (href: string | undefined, num: string, label: string, date: string) => {
    const ch = chapterSlug(abs(href))
    if (!ch || found.has(ch)) return
    const number = num || label.match(/(?:chapter|ch\.?)\s*(\d+(?:\.\d+)?)/i)?.[1] || numberOf(ch, series)
    const title = label.replace(/^\s*(?:chapter|ch\.?)\s*\d+(?:\.\d+)?\s*[:\-–|•·]?\s*/i, '').trim()
    found.set(ch, { number, title: title.length > 100 ? '' : title, date: parseDate(date) })
  }
  for (const m of html.matchAll(/<li\b[^>]*\bdata-num\s*=\s*["']?([^"'\s>]*)["']?[^>]*>([\s\S]*?)<\/li>/gi)) {
    const a = m[2].match(/<a\b[^>]*>/i)?.[0]
    const label = text(m[2].match(/<span\b[^>]*class=["'][^"']*\bchapternum\b[^"']*["'][^>]*>([\s\S]*?)<\/span>/i)?.[1]) || text(m[2].match(/<a\b[^>]*>([\s\S]*?)<\/a>/i)?.[1])
    const date = text(m[2].match(/<span\b[^>]*class=["'][^"']*\bchapterdate\b[^"']*["'][^>]*>([\s\S]*?)<\/span>/i)?.[1]) || text(m[2].match(/<time\b[^>]*>([\s\S]*?)<\/time>/i)?.[1])
    add(a && attr(a, 'href'), decode(m[1]).trim().replace(/-/g, '.'), label, date)
  }
  if (!found.size) {
    // Cadangan: tema lain / markup berubah -> semua anchor berpola chapter milik seri ini.
    for (const m of html.matchAll(/<a\b([^>]*)>([\s\S]*?)<\/a>/gi)) {
      const ch = chapterSlug(abs(attr(m[1], 'href')))
      if (ch && ch.startsWith(series)) add(attr(m[1], 'href'), '', text(m[2]), '')
    }
  }
  return [...found]
    .map(([chapter, c]) => ({ chapter, id: cid(KEY, `${series}:${chapter}`), number: c.number, title: c.title, date: c.date }))
    .filter(c => c.number !== '')
    .sort(byNumber)
}

async function detail(slug: string): Promise<SeriesDetail> {
  let html: string
  try {
    html = await session.html(`/${pathSegment(slug)}/`)
  } catch (e) {
    if (!(e instanceof NotFoundError)) throw e
    html = await session.html(`/manga/${pathSegment(slug)}/`) // sebagian instalasi memakai /manga/<slug>/
  }
  const chapters = parseChapters(html, slug)
  const id = sid(KEY, slug)
  const title = text(
    html.match(/<h1\b[^>]*class=["'][^"']*entry-title[^"']*["'][^>]*>([\s\S]*?)<\/h1>/i)?.[1] ||
      html.match(/<h1[^>]*>([\s\S]*?)<\/h1>/i)?.[1] ||
      html.match(/<title[^>]*>([\s\S]*?)<\/title>/i)?.[1]
  )
    .replace(/\s*[–—|-]\s*Luvyaa.*$/i, '')
    .replace(/^Baca\s+(?:Komik\s+)?/i, '')
    .trim()
  if (!title && !chapters.length) throw new NotFoundError('Komik tidak ditemukan')

  const thumb = html.match(/<div\b[^>]*class=["'][^"']*\bthumb\b[^"']*["'][^>]*>[\s\S]*?<img\b[^>]*>/i)?.[0].match(/<img\b[^>]*>/i)?.[0]
  const og = html.match(/<meta\b[^>]*property=["']og:image["'][^>]*>/i)?.[0]
  const info = infoOf(html)
  const mgen = html.match(/<span\b[^>]*class=["'][^"']*\bmgen\b[^"']*["'][^>]*>([\s\S]*?)<\/span>/i)?.[1]
  const genreSrc = mgen ?? html
  const genres = [...new Set([...genreSrc.matchAll(/<a\b([^>]*)>([\s\S]*?)<\/a>/gi)].filter(a => /\/genres?\/[^/"'?#]+/i.test(attr(a[1], 'href') ?? '')).map(a => text(a[2])).filter(g => g && g.length < 40))]
  const synopsis = paragraphs(
    html.match(/<div\b[^>]*itemprop=["']description["'][^>]*>([\s\S]*?)<\/div>/i)?.[1] ??
      html.match(/<div\b[^>]*class=["'][^"']*\bentry-content\b[^"']*["'][^>]*>([\s\S]*?)<\/div>/i)?.[1] ??
      ''
  ) || text(og && attr(og, 'content'))
  const ratingRaw = html.match(/itemprop=["']ratingValue["'][^>]*>\s*([\d.,]+)/i)?.[1] ?? html.match(/<div\b[^>]*class=["'][^"']*\bnum\b[^"']*["'][^>]*>\s*([\d.,]+)\s*<\/div>/i)?.[1]
  const rating = numOrNull(ratingRaw?.replace(',', '.'))
  const year = (info.get('released') ?? info.get('rilis') ?? '').match(/\b(?:19|20)\d{2}\b/)?.[0]
  return {
    id,
    provider: KEY,
    title: title || slug,
    cover: (thumb && imgUrl(thumb)) || abs(og && attr(og, 'content')) || '',
    url: `${BASE}/${slug}/`,
    type: (info.get('type') ?? info.get('tipe') ?? '').toLowerCase() || null,
    status: statusOf(info.get('status')),
    genres,
    rating: rating != null && rating > 0 && rating <= 10 ? rating : null,
    chapterCount: chapters.length,
    latestChapter: chapters[0]?.number ?? null,
    sources: [{ provider: KEY, id }],
    synopsis,
    author: info.get('author') ?? info.get('pengarang') ?? '',
    artist: info.get('artist') ?? info.get('ilustrator') ?? '',
    year: numOrNull(year),
    chapters: chapters.map(({ chapter: _c, ...c }) => c)
  }
}

// ---- chapter ----
/** Objek JSON di `ts_reader.run({...})` (daftar gambar per server + prevUrl/nextUrl). Dipindai per kurung kurawal, bukan regex rakus. */
function tsReader(html: string): Record<string, any> | null {
  const i = html.search(/ts_reader\.run\(\s*\{/)
  if (i < 0) return null
  const start = html.indexOf('{', i)
  let depth = 0
  let str = false
  let esc = false
  for (let j = start; j < html.length; j++) {
    const ch = html[j]
    if (str) {
      if (esc) esc = false
      else if (ch === '\\') esc = true
      else if (ch === '"') str = false
    } else if (ch === '"') str = true
    else if (ch === '{') depth++
    else if (ch === '}' && --depth === 0) {
      try {
        return JSON.parse(html.slice(start, j + 1))
      } catch {
        return null
      }
    }
  }
  return null
}

const pageOk = (u: string) => !!u && !NOT_IMG.test(u)

function readerImages(html: string): string[] {
  const out: string[] = []
  const ts = tsReader(html)
  const sources: any[] = Array.isArray(ts?.sources) ? ts!.sources : []
  const best = sources.map(s => (Array.isArray(s?.images) ? (s.images as unknown[]) : [])).sort((a, b) => b.length - a.length)[0] ?? []
  for (const x of best) {
    const u = abs(typeof x === 'string' ? x : '')
    if (pageOk(u)) out.push(u)
  }
  if (!out.length) {
    const at = html.search(/id=["']readerarea["']/i)
    if (at >= 0) {
      let seg = html.slice(at, at + 600_000)
      const cut = seg.search(/class=["'][^"']*\b(?:chnav|nextprev|ch-prev-btn)\b/i)
      if (cut > 0) seg = seg.slice(0, cut)
      for (const tag of seg.match(/<img\b[^>]*>/gi) ?? []) {
        const u = imgUrl(tag)
        if (pageOk(u)) out.push(u)
      }
    }
  }
  if (!out.length) {
    const content = html.match(/<div\b[^>]*class=["'][^"']*\bentry-content\b[^"']*["'][^>]*>([\s\S]*?)<\/div>/i)?.[1] ?? ''
    for (const tag of content.match(/<img\b[^>]*>/gi) ?? []) {
      const u = imgUrl(tag)
      if (pageOk(u)) out.push(u)
    }
  }
  return [...new Set(out)]
}

async function chapter(ref: string): Promise<ChapterContent> {
  const [slug, ch] = splitOnce(ref)
  const html = await session.html(`/${pathSegment(ch)}/`)
  const images = readerImages(html)
  if (!images.length) throw new UpstreamError(`gambar chapter tidak ditemukan (html ${html.length}B, ${(html.match(/<img\b/gi) ?? []).length} img)`)

  // prev/next harus berupa chapter milik seri yang sama (bukan beranda / "#").
  const link = (href?: string | null): string | null => {
    const target = chapterSlug(abs(href))
    return target && target !== ch && target.startsWith(slug) ? cid(KEY, `${slug}:${target}`) : null
  }
  const ts = tsReader(html)
  let prev = link(typeof ts?.prevUrl === 'string' ? ts.prevUrl : null)
  let next = link(typeof ts?.nextUrl === 'string' ? ts.nextUrl : null)
  for (const m of html.matchAll(/<link\b[^>]*>/gi)) {
    const rel = (attr(m[0], 'rel') ?? '').toLowerCase()
    if (rel === 'prev') prev ??= link(attr(m[0], 'href'))
    else if (rel === 'next') next ??= link(attr(m[0], 'href'))
  }
  for (const m of html.matchAll(/<a\b([^>]*)>([\s\S]*?)<\/a>/gi)) {
    const target = link(attr(m[1], 'href'))
    if (!target) continue
    const rel = (attr(m[1], 'rel') ?? '').toLowerCase()
    const cls = (attr(m[1], 'class') ?? '').toLowerCase()
    const label = text(m[2]).toLowerCase()
    if (!prev && (rel.includes('prev') || /\bprev(?:_page|-btn)?\b|ch-prev/.test(cls) || /\bprev(?:ious)?\b|sebelumnya/.test(label))) prev = target
    else if (!next && (rel.includes('next') || /\bnext(?:_page|-btn)?\b|ch-next/.test(cls) || /\bnext\b|berikutnya|selanjutnya/.test(label))) next = target
  }

  return {
    id: cid(KEY, `${slug}:${ch}`),
    seriesId: sid(KEY, slug),
    number: numberOf(ch, slug),
    images,
    prev,
    next,
    imageHeaders: imageHeaders()
  }
}

const imageHeaders = (): Record<string, string> => ({ 'user-agent': session.userAgent, referer: `${BASE}/`, origin: BASE, accept: 'image/avif,image/webp,image/apng,image/*,*/*;q=0.8' })

export function createLuvyaa(): ProviderAdapter {
  return {
    key: KEY,
    name: 'Luvyaa',
    baseUrl: BASE,
    search: (q, { page }) => search(q, page),
    browse,
    catalog: ({ page }) => list({ page, order: ORDER.latest }),
    async listGenres() {
      return [...new Set([...(await siteGenres('')).values()].map(g => g.name))]
    },
    latest: ({ page, type }) => list({ page, order: ORDER.latest, type: type && SITE_TYPES.includes(type.toLowerCase()) ? type.toLowerCase() : undefined }),
    detail: ref => detail(ref),
    chapter: ref => chapter(ref),
    imageHeaders
  }
}
