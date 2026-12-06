import { NotFoundError, TimeoutError, UpstreamError } from '../core/errors.js'
import { cid, pathSegment, sid, splitOnce } from '../core/util.js'
import type { ChapterContent, ChapterSummary, ProviderAdapter, SeriesDetail, SeriesStatus, SeriesSummary } from '../core/types.js'

/**
 * Manhwadesu (tema WordPress "Themesia": /komik/<slug>/ untuk seri, /<slug>-chapter-N/ untuk chapter, `ts_reader.run({...})` untuk gambar).
 * Konten DEWASA: provider ini sengaja dipisah dari katalog publik (lihat ADULT_PROVIDERS) dan hanya dilayani lewat /adult/* serta
 * /series & /chapters untuk pengguna Premium yang mengaktifkannya.
 */
const KEY = 'manhwadesu'
const BASE = (process.env.MANHWADESU_BASE || 'https://manhwadesu.rest').replace(/\/+$/, '')
const UA = process.env.MANHWADESU_UA || 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36'
/** Opsional: `cf_clearance=...` hasil browser (sepasang dengan MANHWADESU_UA) bila situs menampilkan tantangan Cloudflare. */
const COOKIE = process.env.MANHWADESU_COOKIE || ''
const TIMEOUT_MS = 9000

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

const BLOCKED = /just a moment|cf-browser-verification|attention required|enable javascript and cookies/i
const blocked = (body: string) => body.length < 15000 && (BLOCKED.test(body) || (/challenge-platform/i.test(body) && /cf_chl_opt/i.test(body)))

async function http(path: string): Promise<string> {
  let res: Response
  try {
    res = await fetch(/^https?:\/\//.test(path) ? path : BASE + path, {
      signal: AbortSignal.timeout(TIMEOUT_MS),
      headers: {
        'user-agent': UA,
        accept: 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
        'accept-language': 'id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7',
        referer: `${BASE}/`,
        ...(COOKIE ? { cookie: COOKIE } : {})
      }
    })
  } catch (e) {
    if ((e as Error)?.name === 'TimeoutError' || (e as Error)?.name === 'AbortError') throw new TimeoutError('Manhwadesu timeout')
    throw new UpstreamError(`Manhwadesu gagal (${(e as Error)?.message || 'error'})`)
  }
  if (res.status === 404) {
    await res.body?.cancel()
    throw new NotFoundError('Not found upstream')
  }
  if (!res.ok) {
    await res.body?.cancel()
    const mit = res.headers.get('cf-mitigated')
    throw new UpstreamError(`HTTP ${res.status}${mit ? ` [cf-mitigated: ${mit}]` : ''}`, res.status)
  }
  const body = await res.text()
  if (blocked(body)) throw new UpstreamError('diblokir Cloudflare (halaman tantangan); isi MANHWADESU_COOKIE + MANHWADESU_UA', 403)
  return body
}

// ---------------------------------------------------------------- parsing util
const abs = (href?: string | null): string => {
  if (!href) return ''
  const h = decode(href).trim()
  if (!h || /^(data|blob|javascript):/i.test(h) || h.startsWith('#')) return ''
  try {
    return new URL(h.startsWith('//') ? `https:${h}` : h, BASE + '/').toString()
  } catch {
    return ''
  }
}

const NOT_COVER = /gravatar\.com|\/avatar|logo|favicon|\/icons?\/|emoji|spinner|loading|placeholder|blank\.|\/ads?\//i
const IMG_ATTRS = ['data-src', 'data-lazy-src', 'data-original', 'data-cfsrc', 'data-wpfc-original-src', 'src']

function imgUrl(tag: string): string {
  for (const k of IMG_ATTRS) {
    const u = abs(attr(tag, k))
    if (u && !NOT_COVER.test(u)) return u
  }
  const set = attr(tag, 'srcset')?.split(',')[0]?.trim().split(/\s+/)[0]
  const u = abs(set)
  return u && !NOT_COVER.test(u) ? u : ''
}

const coverIn = (html: string): string => {
  for (const tag of html.match(/<img\b[^>]*>/gi) ?? []) {
    const u = imgUrl(tag)
    if (u) return u
  }
  const bg = html.match(/data-bg\s*=\s*["']([^"']+)["']|background-image\s*:\s*url\(["']?([^"')]+)["']?\)/i)
  return abs(bg?.[1] ?? bg?.[2])
}

function statusOf(s: unknown): SeriesStatus | null {
  const v = String(s ?? '').toLowerCase()
  if (/hiatus/.test(v)) return 'hiatus'
  if (/complete|tamat|selesai|end\b/.test(v)) return 'completed'
  if (/ongoing|on going|berjalan/.test(v)) return 'ongoing'
  return null
}

const TYPE_RE = /\b(Manhwa|Manga|Manhua|Doujin(?:shi)?|One-?shot)\b/i
const typeOf = (s: string): string | null => {
  const m = s.match(TYPE_RE)?.[1]
  return m ? m.toLowerCase().replace(/^doujin.*/, 'doujin').replace('-', '') : null
}

/** `/komik/<slug>/` -> slug (halaman seri); selain itu null. */
function seriesSlug(href: string): string | null {
  let u: URL
  try {
    u = new URL(href)
  } catch {
    return null
  }
  if (u.origin !== new URL(BASE).origin) return null
  const p = u.pathname.split('/').filter(Boolean)
  if (p[0] !== 'komik' || !p[1] || p[1] === 'page' || p.length > 2) return null
  return decodeURIComponent(p[1])
}

/** URL chapter = satu segmen di root, mengandung "chapter". */
function chapterSlug(href: string): string | null {
  let u: URL
  try {
    u = new URL(href)
  } catch {
    return null
  }
  if (u.origin !== new URL(BASE).origin) return null
  const p = u.pathname.split('/').filter(Boolean)
  if (p.length !== 1 || !/chapter|-ch-|-ch\d/i.test(p[0])) return null
  return decodeURIComponent(p[0])
}

/** `...-chapter-12-5` -> "12.5"; `...-chapter-3` -> "3". */
function numberFrom(label: string, slug: string): string {
  const t = label.match(/\b(?:chapter|ch\.?|episode|ep\.?)\s*(\d+(?:[.,]\d+)?)/i)?.[1]
  if (t) return t.replace(',', '.')
  const u = slug.match(/chapter-(\d+(?:-\d+)?)/i)?.[1]
  return (u ?? slug).replace('-', '.')
}

const UNIT_MS: Record<string, number> = { detik: 1e3, menit: 6e4, jam: 36e5, hari: 864e5, minggu: 6048e5, bulan: 2592e6, tahun: 31536e6, second: 1e3, minute: 6e4, hour: 36e5, day: 864e5, week: 6048e5, month: 2592e6, year: 31536e6 }
function dateOf(raw: string, now = Date.now()): string | null {
  const t = raw.toLowerCase()
  const rel = t.match(/(\d+)\s*(detik|menit|jam|hari|minggu|bulan|tahun|second|minute|hour|day|week|month|year)s?\s*(?:yang\s+lalu|lalu|ago)/)
  if (rel) return new Date(now - Number(rel[1]) * UNIT_MS[rel[2]]).toISOString()
  const iso = raw.match(/\d{4}-\d{2}-\d{2}/)?.[0]
  if (iso) return new Date(iso + 'T00:00:00Z').toISOString()
  const d = Date.parse(raw.match(/[A-Za-z]{3,9}\s+\d{1,2},\s+\d{4}|\d{1,2}\s+[A-Za-z]{3,9}\s+\d{4}/)?.[0] ?? '')
  return Number.isFinite(d) && d <= now + 864e5 ? new Date(d).toISOString() : null
}

// ---------------------------------------------------------------- daftar (search / latest)
const CARD_START = /<(?:article|div|li)\b[^>]*class\s*=\s*["'][^"']*\b(?:bsx|utao|bixbox-item|slide-item|series-item|listupd-item|pop-item)\b[^"']*["'][^>]*>/gi

function parseCards(html: string): SeriesSummary[] {
  const starts = [...html.matchAll(CARD_START)].map(m => m.index ?? 0)
  const blocks = starts.map((s, i) => html.slice(s, Math.min(starts[i + 1] ?? html.length, s + 4000)))
  const out: SeriesSummary[] = []
  const seen = new Set<string>()
  for (const block of blocks) {
    let slug: string | null = null
    let title = ''
    for (const m of block.matchAll(/<a\b([^>]*)>([\s\S]*?)<\/a>/gi)) {
      const s = seriesSlug(abs(attr(m[1], 'href')))
      if (!s) continue
      slug ??= s
      if (s !== slug) continue
      const t = decode(attr(m[1], 'title') ?? '') || text(m[2]).replace(/\b(?:chapter|ch\.?)\s*\d.*$/i, '').trim() || decode(m[2].match(/<img\b[^>]*alt\s*=\s*["']([^"']+)["']/i)?.[1] ?? '')
      if (t && t.length > 1 && !/^(bookmark|daftar komik)$/i.test(t)) {
        title = t
        break
      }
    }
    if (!slug || seen.has(slug)) continue
    if (!title) title = decode(block.match(/class\s*=\s*["'][^"']*\b(?:tt|title)\b[^"']*["'][^>]*>([\s\S]*?)<\//i)?.[1] ?? '').trim()
    if (!title) continue
    seen.add(slug)
    const latest = text(block.match(/class\s*=\s*["'][^"']*\b(?:epxs|lch|ch-link)\b[^"']*["'][^>]*>([\s\S]*?)<\//i)?.[1] ?? '') || block.match(/\b(?:Chapter|Ch\.?)\s*\d+(?:\.\d+)?/i)?.[0] || null
    const rate = parseFloat(text(block.match(/class\s*=\s*["'][^"']*\b(?:numscore|score|rating)\b[^"']*["'][^>]*>([\s\S]*?)<\//i)?.[1] ?? ''))
    out.push({
      id: sid(KEY, slug),
      provider: KEY,
      title,
      cover: coverIn(block),
      url: `${BASE}/komik/${encodeURIComponent(slug)}/`,
      type: typeOf(block),
      status: statusOf(block.match(/class\s*=\s*["'][^"']*\bstatus\b[^"']*["'][^>]*>([\s\S]*?)<\//i)?.[1] ?? '') ?? (/\bcompleted\b/i.test(block) ? 'completed' : /\bongoing\b/i.test(block) ? 'ongoing' : null),
      genres: [],
      rating: Number.isFinite(rate) && rate > 0 && rate <= 10 ? rate : null,
      chapterCount: null,
      latestChapter: latest ? latest.trim() : null,
      sources: [{ provider: KEY, id: sid(KEY, slug) }]
    })
  }
  return out
}

async function latest(page: number, limit: number): Promise<SeriesSummary[]> {
  const path = `/komik/${page > 1 ? `page/${page}/` : ''}?order=update`
  return parseCards(await http(path)).slice(0, limit)
}

async function search(q: string, page: number, limit: number): Promise<SeriesSummary[]> {
  const path = `${page > 1 ? `/page/${page}` : ''}/?s=${encodeURIComponent(q)}`
  return parseCards(await http(path)).slice(0, limit)
}

// ---------------------------------------------------------------- detail
const field = (html: string, labels: string): string => {
  const row = html.match(new RegExp(`<(?:tr|li|div|p|span)\\b[^>]*>(?:(?!<(?:tr|li|p)\\b)[\\s\\S]){0,40}?(?:${labels})\\s*:?(?:[\\s\\S]{0,200}?)<\\/(?:tr|li|div|p|span)>`, 'i'))?.[0]
  if (!row) return ''
  const t = text(row)
  const v = t.replace(new RegExp(`^.*?(?:${labels})\\s*:?\\s*`, 'i'), '').trim()
  return v.length < 120 ? v : ''
}

async function detail(ref: string): Promise<SeriesDetail> {
  const slug = ref
  const html = await http(`/komik/${pathSegment(slug)}/`)
  const title = text(html.match(/<h1\b[^>]*class\s*=\s*["'][^"']*entry-title[^"']*["'][^>]*>([\s\S]*?)<\/h1>/i)?.[1] ?? html.match(/<h1\b[^>]*>([\s\S]*?)<\/h1>/i)?.[1] ?? '') ||
    decode(html.match(/<meta\b[^>]*property\s*=\s*["']og:title["'][^>]*content\s*=\s*["']([^"']+)["']/i)?.[1] ?? '').replace(/\s*[-|]\s*Manhwadesu.*$/i, '')
  if (!title) throw new UpstreamError('detail seri tidak terbaca')

  const thumb = html.match(/<div\b[^>]*class\s*=\s*["'][^"']*(?:thumb|seriestucon)[^"']*["'][^>]*>([\s\S]{0,1500}?)<\/div>/i)?.[1] ?? ''
  const og = abs(html.match(/<meta\b[^>]*property\s*=\s*["']og:image["'][^>]*content\s*=\s*["']([^"']+)["']/i)?.[1])
  const cover = coverIn(thumb) || og

  const descBox = html.match(/<div\b[^>]*(?:class\s*=\s*["'][^"']*(?:entry-content|sinopsis|synopsis|summary|desc)[^"']*["']|itemprop\s*=\s*["']description["'])[^>]*>([\s\S]*?)<\/div>/i)?.[1] ?? ''
  const paras = [...descBox.matchAll(/<p\b[^>]*>([\s\S]*?)<\/p>/gi)].map(p => text(p[1])).filter(Boolean)
  const synopsis = (paras.length ? paras.join('\n\n') : text(descBox)) || decode(html.match(/<meta\b[^>]*name\s*=\s*["']description["'][^>]*content\s*=\s*["']([^"']+)["']/i)?.[1] ?? '')

  const genreScope = html.match(/<(?:div|span|p)\b[^>]*class\s*=\s*["'][^"']*(?:seriestugenre|mgen|genres?)[^"']*["'][^>]*>([\s\S]*?)<\/(?:div|span|p)>/i)?.[1] ?? html
  const genres = [...new Set([...genreScope.matchAll(/<a\b[^>]*href\s*=\s*["'][^"']*\/genre\/[^"']*["'][^>]*>([\s\S]*?)<\/a>/gi)].map(m => text(m[1])).filter(Boolean))]

  const rate = parseFloat(text(html.match(/itemprop\s*=\s*["']ratingValue["'][^>]*>([^<]+)</i)?.[1] ?? html.match(/class\s*=\s*["'][^"']*(?:numscore)[^"']*["'][^>]*>([^<]+)</i)?.[1] ?? ''))
  const year = Number(field(html, 'Released|Rilis|Tahun').match(/\b(19|20)\d{2}\b/)?.[0]) || null

  const listBox = html.match(/<(?:div|ul)\b[^>]*(?:id\s*=\s*["'][^"']*chapterlist[^"']*["']|class\s*=\s*["'][^"']*(?:eplister|chapterlist)[^"']*["'])[^>]*>([\s\S]*?)<\/ul>/i)?.[1] ?? html
  const chapters: ChapterSummary[] = []
  const seen = new Set<string>()
  for (const li of listBox.matchAll(/<li\b[^>]*>([\s\S]*?)<\/li>/gi)) {
    const a = li[1].match(/<a\b([^>]*)>([\s\S]*?)<\/a>/i)
    if (!a) continue
    const cs = chapterSlug(abs(attr(a[1], 'href')))
    if (!cs || seen.has(cs)) continue
    seen.add(cs)
    const label = text(li[1].match(/class\s*=\s*["'][^"']*chapternum[^"']*["'][^>]*>([\s\S]*?)<\//i)?.[1] ?? '') || text(a[2]).replace(/\b\d+\s+(?:detik|menit|jam|hari|minggu|bulan|tahun).*$/i, '').trim()
    const num = attr(li[0], 'data-num') || numberFrom(label, cs)
    const when = dateOf(text(li[1].match(/class\s*=\s*["'][^"']*chapterdate[^"']*["'][^>]*>([\s\S]*?)<\//i)?.[1] ?? '') || text(li[1]))
    chapters.push({ id: cid(KEY, `${slug}:${cs}`), number: num, title: label || `Chapter ${num}`, date: when })
  }
  chapters.sort((a, b) => (parseFloat(b.number) || 0) - (parseFloat(a.number) || 0))

  const meta = text(html.slice(0, 60000))
  return {
    id: sid(KEY, slug),
    provider: KEY,
    title,
    cover,
    url: `${BASE}/komik/${pathSegment(slug)}/`,
    type: typeOf(field(html, 'Type|Tipe') || meta.slice(0, 3000)),
    status: statusOf(field(html, 'Status')),
    genres,
    rating: Number.isFinite(rate) && rate > 0 && rate <= 10 ? rate : null,
    chapterCount: chapters.length || null,
    latestChapter: chapters[0] ? `Chapter ${chapters[0].number}` : null,
    sources: [{ provider: KEY, id: sid(KEY, slug) }],
    synopsis,
    author: field(html, 'Author|Pengarang|Penulis'),
    artist: field(html, 'Artist|Ilustrator'),
    year,
    chapters
  }
}

// ---------------------------------------------------------------- chapter
function balancedJson(s: string, from: number): string | null {
  let depth = 0
  let inStr = false
  let quote = ''
  let esc = false
  for (let i = from; i < s.length; i++) {
    const ch = s[i]
    if (esc) esc = false
    else if (inStr) {
      if (ch === '\\') esc = true
      else if (ch === quote) inStr = false
    } else if (ch === '"' || ch === "'") {
      inStr = true
      quote = ch
    } else if (ch === '{') depth++
    else if (ch === '}' && --depth === 0) return s.slice(from, i + 1)
  }
  return null
}

function readerImages(html: string): { images: string[]; prev: string; next: string } | null {
  const m = /ts_reader\.run\s*\(\s*\{/i.exec(html)
  if (!m) return null
  const raw = balancedJson(html, m.index + m[0].length - 1)
  if (!raw) return null
  try {
    const j = JSON.parse(raw) as { sources?: { images?: string[] }[]; prevUrl?: string; nextUrl?: string }
    const images = (j.sources ?? []).map(s => (s.images ?? []).map(u => abs(String(u).replace(/\\\//g, '/'))).filter(Boolean)).sort((a, b) => b.length - a.length)[0] ?? []
    return { images, prev: j.prevUrl ?? '', next: j.nextUrl ?? '' }
  } catch {
    const arr = raw.match(/"images"\s*:\s*\[([\s\S]*?)\]/)?.[1]
    const images = arr ? [...arr.matchAll(/"([^"]+)"/g)].map(x => abs(x[1].replace(/\\\//g, '/'))).filter(Boolean) : []
    return images.length ? { images, prev: raw.match(/"prevUrl"\s*:\s*"([^"]*)"/)?.[1] ?? '', next: raw.match(/"nextUrl"\s*:\s*"([^"]*)"/)?.[1] ?? '' } : null
  }
}

async function chapter(ref: string): Promise<ChapterContent> {
  const [slug, ch] = splitOnce(ref)
  const html = await http(`/${pathSegment(ch)}/`)
  let images = readerImages(html)?.images ?? []
  if (!images.length) {
    // Fallback: <img class="ts-main-image"> / gambar di #readerarea.
    const tags = (html.match(/<img\b[^>]*>/gi) ?? []).filter(t => /ts-main-image/i.test(attr(t, 'class') ?? ''))
    images = tags.map(imgUrl).filter(Boolean)
  }
  images = [...new Set(images.filter(u => !/readerarea\.svg/i.test(u)))]
  if (!images.length) throw new UpstreamError(`gambar chapter tidak ditemukan (html ${html.length}B)`)

  const r = readerImages(html)
  const link = (href?: string | null) => {
    const s = href ? chapterSlug(abs(href)) : null
    return s && s !== ch ? cid(KEY, `${slug}:${s}`) : null
  }
  let prev = link(r?.prev)
  let next = link(r?.next)
  for (const m of html.matchAll(/<a\b([^>]*)>([\s\S]*?)<\/a>/gi)) {
    const rel = (attr(m[1], 'rel') ?? '').toLowerCase()
    const target = link(attr(m[1], 'href'))
    if (!target) continue
    if (!prev && rel.includes('prev')) prev = target
    else if (!next && rel.includes('next')) next = target
  }
  return { id: cid(KEY, `${slug}:${ch}`), seriesId: sid(KEY, slug), number: numberFrom('', ch), images, prev, next, imageHeaders: imageHeaders() }
}

const imageHeaders = (): Record<string, string> => ({ 'user-agent': UA, referer: `${BASE}/`, origin: BASE, accept: 'image/avif,image/webp,image/apng,image/*,*/*;q=0.8' })

export function createManhwadesu(): ProviderAdapter {
  return {
    key: KEY,
    name: 'Manhwadesu',
    baseUrl: BASE,
    search: (q, { page, limit }) => search(q, page, limit),
    latest: ({ page, limit }) => latest(page, limit),
    detail: ref => detail(ref),
    chapter: ref => chapter(ref),
    imageHeaders
  }
}
