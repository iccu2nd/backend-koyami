import { NotFoundError, TimeoutError, UpstreamError } from '../core/errors.js'
import { cid, isoDate, memo, numOrNull, pathSegment, sid, slugify, splitOnce } from '../core/util.js'
import type { BrowseOptions, ChapterContent, ChapterSummary, ProviderAdapter, SeriesDetail, SeriesStatus, SeriesSummary } from '../core/types.js'
import { cachedSession, clearSession, solve, solverEnabled } from './cloudflare.js'

const KEY = 'luvyaa'
// Luvyaa (tema MangaReader/WordPress) memakai domain berversi (v6, ...); ubah lewat env LUVYAA_BASE.
const BASE = (process.env.LUVYAA_BASE || 'https://v6.luvyaa.co').replace(/\/+$/, '')
const UA = process.env.LUVYAA_UA || 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36'
/** Opsional: cookie `cf_clearance=...` hasil browser (harus sepasang dengan LUVYAA_UA). Tanpa ini, aktifkan CF_SOLVER=1 (lihat cloudflare.ts). */
const COOKIE = process.env.LUVYAA_COOKIE || ''
const TIMEOUT_MS = 8000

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

// ---- HTTP (+ Cloudflare) ----
const BLOCKED = /just a moment|cf-browser-verification|attention required|enable javascript and cookies/i
const blocked = (body: string) => body.length < 15000 && (BLOCKED.test(body) || (/challenge-platform/i.test(body) && /cf_chl_opt/i.test(body)))

interface HttpOptions {
  signal?: AbortSignal
}
interface Raw {
  status: number
  body: string
  mitigated: string | null
}

async function fetchOnce(url: string, o: HttpOptions): Promise<Raw> {
  const timeout = AbortSignal.timeout(TIMEOUT_MS)
  const session = cachedSession(BASE)
  try {
    const res = await fetch(url, {
      signal: o.signal ? AbortSignal.any([timeout, o.signal]) : timeout,
      headers: {
        'user-agent': session?.userAgent ?? UA,
        accept: 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
        'accept-language': 'id,en-US;q=0.9,en;q=0.8',
        referer: `${BASE}/`,
        ...((session?.cookie || COOKIE) ? { cookie: session?.cookie || COOKIE } : {})
      }
    })
    const mitigated = res.headers.get('cf-mitigated')
    if (res.status === 404) {
      await res.body?.cancel()
      return { status: 404, body: '', mitigated }
    }
    // Isi non-2xx hanya dibaca bila mungkin halaman tantangan Cloudflare.
    if (!res.ok && res.status !== 403 && res.status !== 503) {
      await res.body?.cancel()
      return { status: res.status, body: '', mitigated }
    }
    return { status: res.status, body: await res.text(), mitigated }
  } catch (e) {
    if ((e as Error)?.name === 'TimeoutError' || (e as Error)?.name === 'AbortError') throw new TimeoutError('Luvyaa timeout')
    throw new UpstreamError(`Luvyaa gagal (${(e as Error)?.message || 'error'})`)
  }
}

const challenged = (r: Raw) => r.status === 403 || r.status === 503 || (r.status === 200 && blocked(r.body))

async function http(path: string, o: HttpOptions = {}): Promise<string> {
  const url = /^https?:\/\//.test(path) ? path : BASE + path
  let r = await fetchOnce(url, o)
  if (challenged(r) && solverEnabled()) {
    clearSession(BASE)
    await solve(`${BASE}/`) // sesi baru (cf_clearance + UA) lalu ulang sekali
    r = await fetchOnce(url, o)
  }
  if (r.status === 404) throw new NotFoundError('Not found upstream')
  if (r.status < 200 || r.status >= 300) {
    throw new UpstreamError(`HTTP ${r.status}${r.mitigated ? ` [cf-mitigated: ${r.mitigated}]` : ''}`, r.status)
  }
  if (blocked(r.body)) throw new UpstreamError('diblokir Cloudflare (halaman tantangan); isi LUVYAA_COOKIE + LUVYAA_UA atau aktifkan CF_SOLVER=1', 403)
  return r.body
}

// ---- util parsing ----
const abs = (href?: string | null): string => {
  if (!href) return ''
  const h = decode(href).trim()
  if (!h || /^(data|blob|javascript):/i.test(h) || h === '#') return ''
  try {
    return new URL(h.startsWith('//') ? `https:${h}` : h, BASE + '/').toString()
  } catch {
    return ''
  }
}

const NOT_COVER = /gravatar\.com|\/avatar|logo|favicon|\/icons?\/|emoji|spinner|loading|placeholder|blank\./i
function imgUrl(tag: string): string {
  for (const c of [attr(tag, 'data-src'), attr(tag, 'data-lazy-src'), attr(tag, 'data-original'), attr(tag, 'src')]) {
    const u = abs(c)
    if (u && !NOT_COVER.test(u)) return u
  }
  return ''
}

function statusOf(s: unknown): SeriesStatus | null {
  const v = String(s ?? '').toLowerCase()
  if (/hiatus/.test(v)) return 'hiatus'
  if (/complete|tamat|selesai/.test(v)) return 'completed'
  if (/ongoing|on going|berjalan/.test(v)) return 'ongoing'
  return null
}

/** "13/11/2026" (dd/mm/yyyy) -> ISO; selain itu format tanggal umum / relatif ("2 hari lalu"). */
const UNIT_MS: Record<string, number> = { detik: 1e3, second: 1e3, menit: 6e4, minute: 6e4, jam: 36e5, hour: 36e5, hari: 864e5, day: 864e5, minggu: 6048e5, week: 6048e5, bulan: 2592e6, month: 2592e6, tahun: 31536e6, year: 31536e6 }
const REL = /(\d+)\s*(detik|menit|jam|hari|minggu|bulan|tahun|second|minute|hour|day|week|month|year)s?\s*(?:ago|lalu)/i
function dateOf(raw: string, now = Date.now()): string | null {
  const t = raw.trim()
  if (!t) return null
  const dmy = t.match(/^(\d{1,2})[/.-](\d{1,2})[/.-](\d{4})$/)
  if (dmy) {
    const d = new Date(Date.UTC(Number(dmy[3]), Number(dmy[2]) - 1, Number(dmy[1])))
    return d.getUTCDate() === Number(dmy[1]) && d.getTime() <= now + 864e5 ? d.toISOString() : null
  }
  const rel = t.toLowerCase().match(REL)
  if (rel) {
    const ms = UNIT_MS[rel[2]] * parseInt(rel[1], 10)
    const at = now - ms
    return new Date(ms >= 864e5 ? Math.floor(at / 864e5) * 864e5 : at).toISOString()
  }
  const iso = isoDate(t)
  return iso && Date.parse(iso) <= now + 864e5 ? iso : null
}

const CHAPTER_SLUG = /(?:^|-)(?:chapter|ch)-?\d/i
const SECTION_PREFIX = new Set(['manga', 'komik', 'series', 'comic'])
const RESERVED = new Set(['genres', 'genre', 'page', 'tag', 'author', 'artist', 'category', 'bookmark', 'wp-content', 'wp-admin', 'wp-json', 'feed', 'daftar-komik', 'az-list'])

/** URL Luvyaa -> slug seri / slug chapter. Seri: `/<slug>/`; chapter: `/<seri>-chapter-<n>/`. */
function route(href: string): { slug: string; chapter: boolean } | null {
  let u: URL
  try {
    u = new URL(href)
  } catch {
    return null
  }
  if (u.origin !== new URL(BASE).origin) return null
  const p = u.pathname.split('/').filter(Boolean).map(s => {
    try {
      return decodeURIComponent(s)
    } catch {
      return s
    }
  })
  const seg = SECTION_PREFIX.has(p[0]) && p.length === 2 ? p[1] : p.length === 1 ? p[0] : ''
  if (!seg || RESERVED.has(seg) || /\.(?:php|xml|json|jpe?g|png|webp)$/i.test(seg)) return null
  return { slug: seg, chapter: CHAPTER_SLUG.test(seg) }
}

/** `solo-spell-caster-chapter-32` -> "32", `...-chapter-12-5` -> "12.5". */
function numberFromSlug(slug: string): string {
  const m = slug.match(/(?:chapter|ch)-?(\d+(?:[.-]\d+)?)(?:-[a-z]+)?$/i)
  return (m?.[1] ?? '').replace('-', '.')
}

// ---- kartu seri (pencarian / katalog) ----
interface Card {
  slug: string
  title: string
  cover: string
  type: string
  status: string
  latest: string
}

const CARD_START = /<div[^>]*class\s*=\s*["'][^"']*\bbs\b[^"']*["'][^>]*>/gi
const classText = (block: string, cls: string) => {
  const m = block.match(new RegExp(`<(\\w+)[^>]*class\\s*=\\s*["'][^"']*\\b${cls}\\b[^"']*["'][^>]*>([\\s\\S]*?)</\\1>`, 'i'))
  return m ? text(m[2]) : ''
}

/** Kartu `div.bs` tema MangaReader: dipotong per kartu (awal kartu berikutnya = akhir kartu ini). */
function parseCards(html: string): Card[] {
  const starts = [...html.matchAll(CARD_START)].map(m => m.index as number)
  const out = new Map<string, Card>()
  starts.forEach((from, i) => {
    const block = html.slice(from, Math.min(starts[i + 1] ?? html.length, from + 4000))
    const a = block.match(/<a\b([^>]*)>/i)
    const r = a ? route(abs(attr(a[1], 'href'))) : null
    if (!a || !r || r.chapter || out.has(r.slug)) return
    const heading = text(block.match(/<(?:div|h[2-5])[^>]*class\s*=\s*["'][^"']*\btt\b[^"']*["'][^>]*>([\s\S]*?)<\/(?:div|h[2-5])>/i)?.[1])
    const title = text(attr(a[1], 'title')) || heading || text(block.match(/<h[2-5][^>]*>([\s\S]*?)<\/h[2-5]>/i)?.[1])
    if (!title) return
    const img = block.match(/<img\b[^>]*>/i)?.[0]
    out.set(r.slug, {
      slug: r.slug,
      title,
      cover: img ? imgUrl(img) : '',
      type: classText(block, 'type'),
      status: classText(block, 'status'),
      latest: classText(block, 'epxs') || classText(block, 'ch')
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
    url: `${BASE}/${c.slug}/`,
    type: c.type.toLowerCase() || null,
    status: statusOf(c.status),
    genres: [],
    rating: null,
    chapterCount: null,
    latestChapter: c.latest.match(/(\d+(?:\.\d+)?)/)?.[1] ?? (c.latest || null),
    sources: [{ provider: KEY, id }]
  }
}

// ---- pencarian & katalog ----
const ORDERBY = { latest: 'update', popular: 'popular', rating: 'popular', az: 'title' } as const
const SITE_TYPES = ['manga', 'manhwa', 'manhua', 'comic', 'novel']
const SITE_STATUS: Record<string, string> = { ongoing: 'ongoing', completed: 'completed', hiatus: 'hiatus' }
const capitalize = (s: string) => s.charAt(0).toUpperCase() + s.slice(1)

interface ListQuery {
  q?: string
  page?: number
  genre?: string[]
  type?: string
  status?: string
  order?: string
}

/** Daftar `/manga/?...` (filter genre/tipe/status + sortir), halaman > 1 di `/manga/page/N/`. */
async function listing(q: ListQuery): Promise<SeriesSummary[]> {
  const params = new URLSearchParams()
  if (q.q) params.set('s', q.q)
  for (const g of q.genre ?? []) params.append('genre[]', g)
  if (q.status) params.set('status', q.status)
  if (q.type) params.set('type', q.type)
  if (q.order) params.set('order', q.order)
  const page = q.page && q.page > 1 ? `page/${q.page}/` : ''
  const qs = params.toString()
  try {
    return parseCards(await http(`/manga/${page}${qs ? `?${qs}` : ''}`)).map(toSummary)
  } catch (e) {
    if (e instanceof NotFoundError) return [] // halaman melewati batas = habis
    throw e
  }
}

/** Pencarian WordPress bawaan `/?s=` (juga dipakai tombol cari situs). */
async function searchPage(q: string, page: number): Promise<SeriesSummary[]> {
  try {
    return parseCards(await http(`/${page > 1 ? `page/${page}/` : ''}?${new URLSearchParams({ s: q })}`)).map(toSummary)
  } catch (e) {
    if (e instanceof NotFoundError) return []
    throw e
  }
}

async function latest(page: number, limit: number): Promise<SeriesSummary[]> {
  const rows = await listing({ page, order: ORDERBY.latest })
  if (rows.length || page > 1) return rows.slice(0, Math.max(limit, 30))
  return parseCards(await http('/')).map(toSummary).slice(0, limit) // cadangan: beranda
}

// ---- genre ----
/** Genre situs (checkbox `genre[]` di /manga/): slug unified -> slug & nama situs. Di-memo 1 jam. */
const siteGenres = memo(async () => {
  const html = await http('/manga/')
  const map = new Map<string, { slug: string; name: string }>()
  for (const m of html.matchAll(/<input\b[^>]*name\s*=\s*["']genre\[\][^>]*>\s*<label[^>]*>([\s\S]*?)<\/label>/gi)) {
    const slug = attr(m[0], 'value')
    const name = text(m[1])
    if (!slug || !name) continue
    map.set(slugify(name) || slug, { slug, name })
    map.set(slug, { slug, name })
  }
  return map
}, 3_600_000, 1)

async function browse(o: BrowseOptions): Promise<SeriesSummary[]> {
  let genre: { slug: string; name: string } | undefined
  let matched = false
  if (o.genre) {
    const hit = (await siteGenres('').catch(() => undefined))?.get(o.genre)
    matched = !!hit
    // Daftar genre gagal dibaca -> coba slug unified apa adanya (umumnya sama dengan slug situs).
    genre = hit ?? { slug: o.genre, name: o.genre }
  }
  const type = o.type && SITE_TYPES.includes(o.type) ? o.type : ''
  const rows = await listing({
    q: o.q,
    page: o.page,
    genre: genre ? [genre.slug] : [],
    type: type ? capitalize(type) : '',
    status: o.status ? SITE_STATUS[o.status] : undefined,
    order: ORDERBY[o.sort] ?? 'popular'
  })
  return rows.map(r => ({ ...r, type: type || r.type, status: statusOf(o.status) ?? r.status, genres: genre && matched ? [genre.name] : r.genres }))
}

async function search(q: string, page: number, limit: number): Promise<SeriesSummary[]> {
  const res = await Promise.allSettled([searchPage(q, page), listing({ q, page, order: ORDERBY.popular })])
  const rows = [...new Map(res.flatMap(r => (r.status === 'fulfilled' ? r.value : [])).map(s => [s.id, s])).values()]
  if (!rows.length) {
    const failed = res.find((r): r is PromiseRejectedResult => r.status === 'rejected')
    if (failed && res.every(r => r.status === 'rejected')) throw failed.reason
  }
  return rows.slice(0, Math.max(limit, 40))
}

// ---- detail ----
function toLines(html: string): string[] {
  const body = html
    .replace(/<(script|style|svg|noscript|head)\b[\s\S]*?<\/\1>/gi, ' ')
    .replace(/<\/?(?:p|div|li|ul|ol|tr|td|th|h[1-6]|section|article|br|span|dt|dd|label|a|button|strong|b|i)\b[^>]*>/gi, '\n')
    .replace(/<[^>]+>/g, ' ')
  return decode(body)
    .split('\n')
    .map(s => s.replace(/\s+/g, ' ').trim())
    .filter(Boolean)
}

/** Pasangan label/nilai di kotak info (`Status`, `Type`, `Author`, ...): label dan nilai bisa satu baris atau dua baris berurutan. */
function labelValue(lines: string[], labels: string[]): string {
  for (let i = 0; i < lines.length; i++) {
    const l = lines[i].toLowerCase().replace(/\s*:\s*$/, '')
    for (const label of labels) {
      if (l === label) {
        const next = lines[i + 1]
        if (next && next.length < 80 && !/^(status|type|tipe|author|penulis|artist|seniman|released|rilis|tahun|rating|genres?|serialization)\s*:?$/i.test(next)) return next.replace(/^[:\-\s]+/, '')
      } else if (lines[i].toLowerCase().startsWith(label) && /^[\s:\-]/.test(lines[i].slice(label.length)) && lines[i].length - label.length < 70) {
        const rest = lines[i].slice(label.length).replace(/^[\s:\-]+/, '')
        if (rest) return rest
      }
    }
  }
  return ''
}

function synopsisOf(html: string): string {
  const block =
    html.match(/<div[^>]*itemprop\s*=\s*["']description["'][^>]*>([\s\S]*?)<\/div>/i)?.[1] ??
    html.match(/<div[^>]*class\s*=\s*["'][^"']*\bsinopsis\b[^"']*["'][^>]*>([\s\S]*?)<\/div>/i)?.[1] ??
    html.match(/<div[^>]*class\s*=\s*["'][^"']*entry-content-single[^"']*["'][^>]*>([\s\S]*?)<\/div>/i)?.[1]
  if (block) {
    const s = text(block.replace(/<\/p>/gi, '\n').replace(/<br\s*\/?>/gi, '\n')).trim()
    if (s) return s
  }
  const meta = html.match(/<meta[^>]+(?:property=["']og:description["']|name=["']description["'])[^>]*>/i)?.[0]
  return meta ? text(attr(meta, 'content')) : ''
}

function parseChapters(html: string, slug: string): (ChapterSummary & { chapter: string })[] {
  const found = new Map<string, { number: string; title: string; date: string | null }>()
  const add = (href: string, inner: string, attrNum?: string) => {
    const r = route(abs(href))
    if (!r || r.slug === slug) return
    const label = text(inner.match(/<span[^>]*class\s*=\s*["'][^"']*chapternum[^"']*["'][^>]*>([\s\S]*?)<\/span>/i)?.[1] ?? inner.replace(/<span[^>]*chapterdate[\s\S]*?<\/span>/gi, ' '))
    const date = dateOf(text(inner.match(/<span[^>]*class\s*=\s*["'][^"']*chapterdate[^"']*["'][^>]*>([\s\S]*?)<\/span>/i)?.[1] ?? inner.match(/<time[^>]*>([\s\S]*?)<\/time>/i)?.[1]))
    const number = (attrNum && /^\d+(?:\.\d+)?$/.test(attrNum) ? attrNum : '') || label.match(/\bchapter\s*(\d+(?:\.\d+)?)/i)?.[1] || numberFromSlug(r.slug)
    if (!number && !r.chapter) return
    const title = label.replace(/\bchapter\s*\d+(?:\.\d+)?/i, '').replace(/^[\s:\-–|•·]+|[\s:\-–|•·]+$/g, '').trim()
    if (!found.has(r.slug)) found.set(r.slug, { number, title, date })
  }
  // Daftar chapter tema: <li data-num="32"><a href="..."><span class="chapternum">Chapter 32</span><span class="chapterdate">..</span></a></li>
  for (const m of html.matchAll(/<li\b([^>]*\bdata-num\b[^>]*)>([\s\S]*?)<\/li>/gi)) {
    const a = m[2].match(/<a\b([^>]*)>([\s\S]*?)<\/a>/i)
    if (a) add(attr(a[1], 'href') ?? '', a[2], decode(attr(m[1], 'data-num') ?? '').trim())
  }
  if (!found.size) {
    for (const m of html.matchAll(/<a\b([^>]*)>([\s\S]*?)<\/a>/gi)) {
      const r = route(abs(attr(m[1], 'href')))
      if (r?.chapter && r.slug.startsWith(slug)) add(attr(m[1], 'href') ?? '', m[2])
    }
  }
  return [...found]
    .map(([chapter, c]) => ({ chapter, id: cid(KEY, `${slug}:${chapter}`), number: c.number, title: c.title.length > 100 ? '' : c.title, date: c.date }))
    .sort(byNumber)
}

async function detail(slug: string): Promise<SeriesDetail> {
  const html = await http(`/${pathSegment(slug)}/`)
  const lines = toLines(html)
  const chapters = parseChapters(html, slug)
  const id = sid(KEY, slug)
  const title =
    text(html.match(/<h1[^>]*class\s*=\s*["'][^"']*entry-title[^"']*["'][^>]*>([\s\S]*?)<\/h1>/i)?.[1]) ||
    text(html.match(/<h1[^>]*>([\s\S]*?)<\/h1>/i)?.[1]) ||
    text(html.match(/<title[^>]*>([\s\S]*?)<\/title>/i)?.[1]).replace(/\s*[–—|-]\s*Luvyaa.*$/i, '')
  if (!title && !chapters.length) throw new NotFoundError('Komik tidak ditemukan')

  const thumb = html.match(/<div[^>]*class\s*=\s*["'][^"']*\bthumb\b[^"']*["'][^>]*>[\s\S]*?<img\b[^>]*>/i)?.[0].match(/<img\b[^>]*>/i)?.[0] ?? html.match(/<img\b[^>]*wp-post-image[^>]*>/i)?.[0]
  const ogImg = html.match(/<meta[^>]+property=["']og:image["'][^>]*>/i)?.[0]
  const genreBlock = html.match(/<span[^>]*class\s*=\s*["'][^"']*\bmgen\b[^"']*["'][^>]*>([\s\S]*?)<\/span>/i)?.[1]
  const genreSrc = genreBlock ?? html
  const genres = [...new Set([...genreSrc.matchAll(/<a\b([^>]*)>([\s\S]*?)<\/a>/gi)].filter(a => /\/genres?\/[^/"'?#]+/i.test(attr(a[1], 'href') ?? '')).map(a => text(a[2])).filter(g => g && g.length < 40))]
  const status = html.match(/<div[^>]*class\s*=\s*["'][^"']*\bimptdt\b[^"']*["'][^>]*>\s*Status\s*<i[^>]*>([\s\S]*?)<\/i>/i)?.[1] ?? labelValue(lines, ['status'])
  const typeRaw = html.match(/<div[^>]*class\s*=\s*["'][^"']*\bimptdt\b[^"']*["'][^>]*>\s*Type\s*<a[^>]*>([\s\S]*?)<\/a>/i)?.[1] ?? labelValue(lines, ['type', 'tipe'])
  const ratingRaw = html.match(/itemprop\s*=\s*["']ratingValue["'][^>]*>\s*([\d.]+)/i)?.[1] ?? html.match(/class\s*=\s*["'][^"']*numscore[^"']*["'][^>]*>\s*([\d.]+)/i)?.[1]
  const rating = numOrNull(ratingRaw)
  const year = labelValue(lines, ['released', 'rilis', 'tahun']).match(/\b(19|20)\d{2}\b/)?.[0]

  return {
    id,
    provider: KEY,
    title: title || slug,
    cover: (thumb && imgUrl(thumb)) || (ogImg && abs(attr(ogImg, 'content'))) || '',
    url: `${BASE}/${slug}/`,
    type: text(typeRaw).toLowerCase() || null,
    status: statusOf(text(status)),
    genres,
    rating: rating != null && rating > 0 && rating <= 10 ? rating : null,
    chapterCount: chapters.length,
    latestChapter: chapters[0]?.number ?? null,
    sources: [{ provider: KEY, id }],
    synopsis: synopsisOf(html),
    author: labelValue(lines, ['author', 'pengarang', 'penulis']),
    artist: labelValue(lines, ['artist', 'ilustrator', 'seniman']),
    year: numOrNull(year),
    chapters: chapters.map(({ chapter: _c, ...c }) => c)
  }
}

// ---- chapter ----
const NON_PAGE = /\/wp-content\/(?:plugins|themes)\/|avatar|gravatar|logo|\bicon|emoji|banner|\/ads?\/|wpadmngr|admaven|\.svg(?:[?#]|$)|\.gif(?:[?#]|$)/i

function blockImages(block: string): string[] {
  const out: string[] = []
  for (const tag of block.match(/<img\b[^>]*>/gi) ?? []) {
    const u = [attr(tag, 'data-src'), attr(tag, 'data-lazy-src'), attr(tag, 'data-original'), attr(tag, 'src')].map(abs).find(x => x && !NON_PAGE.test(x))
    if (u) out.push(u)
  }
  return out
}

/** Pembaca tema (ts_reader.run({... "images":[...]})): daftar gambar lengkap, juga bila di HTML dimuat lewat JS. */
function scriptImages(html: string): string[] {
  const raw = html.match(/"images"\s*:\s*(\[[\s\S]*?\])/i)?.[1]
  if (raw) {
    try {
      const arr = JSON.parse(raw)
      if (Array.isArray(arr)) return arr.map(x => abs(typeof x === 'string' ? x : '')).filter(u => u && !NON_PAGE.test(u))
    } catch {}
  }
  const run = html.match(/ts_reader\.run\(\s*(\{[\s\S]*?\})\s*\)/i)?.[1] ?? ''
  return [...run.matchAll(/(?:https?:)?(?:\\?\/){2}[^\s"'\\)]+\.(?:jpe?g|png|webp|avif)(?:\?[^\s"'\\)]*)?/gi)].map(m => abs(m[0].replace(/\\\//g, '/'))).filter(u => u && !NON_PAGE.test(u))
}

function pageImages(html: string): string[] {
  const area =
    html.match(/<div[^>]*id\s*=\s*["']readerarea["'][^>]*>([\s\S]*?)<\/div>\s*(?:<div[^>]*class\s*=\s*["'][^"']*(?:chapter-nav|nextprev|comments|wpdcom)|<\/article>|<\/main>)/i)?.[1] ??
    html.match(/<div[^>]*id\s*=\s*["']readerarea["'][^>]*>([\s\S]*?)<\/div>/i)?.[1] ??
    html.match(/<div[^>]*class\s*=\s*["'][^"']*\breaderarea\b[^"']*["'][^>]*>([\s\S]*?)<\/div>/i)?.[1]
  const a = [...new Set(area ? blockImages(area) : [])]
  const b = [...new Set(scriptImages(html))]
  if (b.length > a.length) return b // reader JS lengkap > <img> awal (lazy)
  if (a.length) return a
  const content = html.match(/<div[^>]*class\s*=\s*["'][^"']*entry-content[^"']*["'][^>]*>([\s\S]*?)<\/div>/i)?.[1]
  return [...new Set(content ? blockImages(content) : [])]
}

async function chapter(ref: string): Promise<ChapterContent> {
  const [slug, ch] = splitOnce(ref)
  const html = await http(`/${pathSegment(ch)}/`)
  const images = pageImages(html)
  if (!images.length) throw new UpstreamError(`gambar chapter tidak ditemukan (html ${html.length}B, ${(html.match(/<img\b/gi) ?? []).length} img)`)

  const link = (href?: string | null) => {
    const r = route(abs(href?.replace(/\\\//g, '/')))
    return r?.chapter && r.slug !== ch ? cid(KEY, `${slug}:${r.slug}`) : null
  }
  let prev: string | null = link(html.match(/"prevUrl"\s*:\s*"([^"]*)"/)?.[1])
  let next: string | null = link(html.match(/"nextUrl"\s*:\s*"([^"]*)"/)?.[1])
  if (!prev || !next) {
    for (const m of html.matchAll(/<a\b([^>]*)>([\s\S]*?)<\/a>/gi)) {
      const label = text(m[2]).toLowerCase()
      const rel = (attr(m[1], 'rel') ?? '').toLowerCase()
      const cls = (attr(m[1], 'class') ?? '').toLowerCase()
      const target = link(attr(m[1], 'href'))
      if (!target) continue
      if (!prev && (rel.includes('prev') || /prev|sebelumnya/.test(cls) || /\bprev(ious)?\b|sebelumnya/.test(label))) prev = target
      else if (!next && (rel.includes('next') || /next|selanjutnya|berikutnya/.test(cls) || /\bnext\b|selanjutnya|berikutnya/.test(label))) next = target
    }
  }

  return {
    id: cid(KEY, `${slug}:${ch}`),
    seriesId: sid(KEY, slug),
    number: numberFromSlug(ch),
    images,
    prev,
    next,
    imageHeaders: imageHeaders()
  }
}

// Gambar chapter ada di CDN terpisah (mis. img1.cdn-nyaa.link) dan memerlukan referer situs.
const imageHeaders = (): Record<string, string> => ({ 'user-agent': cachedSession(BASE)?.userAgent ?? UA, referer: `${BASE}/`, origin: BASE, accept: 'image/avif,image/webp,image/apng,image/*,*/*;q=0.8' })

export function createLuvyaa(): ProviderAdapter {
  return {
    key: KEY,
    name: 'Luvyaa',
    baseUrl: BASE,
    search: (q, { page, limit }) => search(q, page, limit),
    browse,
    catalog: ({ page }) => listing({ page, order: ORDERBY.latest }),
    async listGenres() {
      return [...new Set([...(await siteGenres('')).values()].map(g => g.name))]
    },
    latest: ({ page, limit }) => latest(page, limit),
    detail: ref => detail(ref),
    chapter: ref => chapter(ref),
    imageHeaders
  }
}
