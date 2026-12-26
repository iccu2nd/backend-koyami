import { NotFoundError, TimeoutError, UpstreamError } from '../core/errors.js'
import { cid, pathSegment, sid, splitOnce } from '../core/util.js'
import type { BrowseOptions, ChapterContent, ChapterSummary, ProviderAdapter, SeriesDetail, SeriesStatus, SeriesSummary } from '../core/types.js'

const KEY = 'komiku'
const BASE = (process.env.KOMIKU_BASE || 'https://komiku.org').replace(/\/+$/, '')
const API = (process.env.KOMIKU_API || 'https://api.komiku.org').replace(/\/+$/, '')
const UA = 'Mozilla/5.0 (X11; Linux x86_64; rv:162.0) Gecko/20100101 Firefox/162.0'
const TIMEOUT_MS = 8000

const decode = (s: string) =>
  s
    .replace(/&#0*(\d+);/g, (_, n) => String.fromCodePoint(Number(n)))
    .replace(/&#x([0-9a-f]+);/gi, (_, h) => String.fromCodePoint(parseInt(h, 16)))
    .replace(/&nbsp;/g, ' ')
    .replace(/&quot;/g, '"')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&amp;/g, '&')
const text = (s: unknown) => decode(String(s ?? '').replace(/<[^>]+>/g, ' ')).replace(/\s+/g, ' ').trim()
const attr = (tag: string, name: string) => tag.match(new RegExp(`\\s${name}\\s*=\\s*(?:"([^"]*)"|'([^']*)')`, 'i'))?.slice(1).find(v => v !== undefined)
const abs = (href: string | undefined, base = BASE): string => {
  const h = decode(href ?? '').trim()
  if (!h || h === '#' || /^(data|javascript):/i.test(h)) return ''
  try {
    return new URL(h, base + '/').toString()
  } catch {
    return ''
  }
}
const imgSrc = (tag: string) => abs(attr(tag, 'data-src') || attr(tag, 'data-lazy-src') || attr(tag, 'data-original') || attr(tag, 'src'))

const mangaSlug = (url: string): string | null => url.match(/\/manga\/([^/?#]+)/)?.[1] ?? null
const chapterSlug = (url: string): string | null => {
  const m = url.match(/^https?:\/\/[^/]+\/(?:ch\/)?([^/?#]*-chapter-[^/?#]+)\/?(?:[?#]|$)/i)
  return m ? decodeURIComponent(m[1]) : null
}
const numberOf = (slug: string) => slug.match(/-chapter-(\d+(?:[-.]\d+)?)/i)?.[1]?.replace('-', '.') ?? ''

async function http(url: string): Promise<string> {
  let res: Response
  try {
    res = await fetch(url, {
      signal: AbortSignal.timeout(TIMEOUT_MS),
      headers: { 'user-agent': UA, 'accept-language': 'id-ID,id;q=0.9,en;q=0.8', referer: `${BASE}/`, ...(url.startsWith(API) ? { origin: BASE } : {}) }
    })
  } catch (e) {
    if ((e as Error)?.name === 'TimeoutError') throw new TimeoutError('Komiku timeout')
    throw new UpstreamError(`Komiku gagal (${(e as Error)?.message || 'error'})`)
  }
  if (res.status === 404) {
    await res.body?.cancel()
    throw new NotFoundError('Not found upstream')
  }
  if (!res.ok) {
    await res.body?.cancel()
    throw new UpstreamError(`HTTP ${res.status}`, res.status)
  }
  return res.text()
}

export function parseCards(html: string): SeriesSummary[] {
  const out = new Map<string, SeriesSummary>()
  for (const box of html.split(/<div\b[^>]*class=["'][^"']*\bbge\b[^"']*["'][^>]*>/i).slice(1)) {
    const links = [...box.matchAll(/<a\b([^>]*)>([\s\S]*?)<\/a>/gi)].map(m => ({ url: abs(attr(m[1], 'href')), inner: m[2] }))
    const main = links.find(l => mangaSlug(l.url))
    const slug = main && mangaSlug(main.url)
    if (!slug) continue
    const img = box.match(/<img\b[^>]*>/i)?.[0]
    const title = text(box.match(/<h3\b[^>]*>([\s\S]*?)<\/h3>/i)?.[1]) || text(img && attr(img, 'alt'))
    if (!title) continue
    const type = text(box.match(/class=["'][^"']*\btpe1_inf\b[^"']*["'][^>]*>([\s\S]*?)<\/div>/i)?.[1]).split(' ')[0].toLowerCase()
    const latest = links.map(l => text(l.inner)).find(t => /terbaru/i.test(t))?.match(/(\d+(?:\.\d+)?)\s*$/)?.[1] ?? null
    const id = sid(KEY, slug)
    out.set(id, {
      id, provider: KEY, title, cover: img ? imgSrc(img) : '', url: `${BASE}/manga/${slug}/`,
      type: ['manga', 'manhwa', 'manhua'].includes(type) ? type : null,
      status: null, genres: [], rating: null, chapterCount: null, latestChapter: latest, sources: [{ provider: KEY, id }]
    })
  }
  return [...out.values()]
}

// Kartu beranda: <article class="ls2">
function parseHomeCards(html: string): SeriesSummary[] {
  const out = new Map<string, SeriesSummary>()
  for (const [, box] of html.matchAll(/<article\b[^>]*class=["'][^"']*\bls2\b[^"']*["'][^>]*>([\s\S]*?)<\/article>/gi)) {
    const links = [...box.matchAll(/<a\b([^>]*)>([\s\S]*?)<\/a>/gi)].map(m => ({ tag: m[1], url: abs(attr(m[1], 'href')), inner: m[2] }))
    const main = links.find(l => mangaSlug(l.url))
    const slug = main && mangaSlug(main.url)
    const title = text(box.match(/<h3\b[^>]*>([\s\S]*?)<\/h3>/i)?.[1])
    if (!slug || !title) continue
    const img = box.match(/<img\b[^>]*>/i)?.[0]
    const type = box.match(/(?:alt|title)=["']Baca (?:Komik )?(Manga|Manhwa|Manhua)\b/i)?.[1]?.toLowerCase() ?? null
    const chapter = links.map(l => chapterSlug(l.url)).find(Boolean)
    const id = sid(KEY, slug)
    if (out.has(id)) continue
    out.set(id, {
      id, provider: KEY, title, cover: img ? imgSrc(img) : '', url: `${BASE}/manga/${slug}/`,
      type, status: null, genres: [], rating: null, chapterCount: null, latestChapter: chapter ? numberOf(chapter) || null : null, sources: [{ provider: KEY, id }]
    })
  }
  return [...out.values()]
}

// Hanya bagian "Baca Komik Terbaru", tanpa Peringkat / Baru Ditambahkan
export function parseHomeLatest(html: string): SeriesSummary[] {
  const start = html.search(/<section\b[^>]*id=["']Terbaru["']/i)
  if (start < 0) return []
  return parseHomeCards(html.slice(start).split(/<\/section>/i)[0])
}

export function parseGenres(html: string): string[] {
  const select = html.match(/<select\b[^>]*name=["']genre["'][^>]*>([\s\S]*?)<\/select>/i)?.[1] ?? ''
  const options = [...select.matchAll(/<option\b[^>]*value=["'][a-z0-9-]+["'][^>]*>([^<]+)<\/option>/gi)].map(m => text(m[1]))
  // Genre tanpa judul "(0)" dibuang
  return [...new Set(options.filter(o => !/\(0\)$/.test(o)).map(o => o.replace(/\s*\([\d.,]+\)$/, '')).filter(Boolean))]
}

const statusOf = (v: string): SeriesStatus | null => (/hiatus/i.test(v) ? 'hiatus' : /end|tamat|complete|selesai/i.test(v) ? 'completed' : /ongoing|berjalan/i.test(v) ? 'ongoing' : null)

const dateOf = (v: string): string | null => {
  const m = v.match(/(\d{2})\/(\d{2})\/(\d{4})/)
  if (!m) return null
  const d = new Date(Date.UTC(Number(m[3]), Number(m[2]) - 1, Number(m[1])))
  return Number.isNaN(d.getTime()) ? null : d.toISOString()
}

// Nama penulis dari markup schema.org (itemprop="author"); nama situs diabaikan
export function parseAuthor(html: string): string {
  const name = text(html.match(/itemprop=["']author["'][^>]*>\s*<meta\b[^>]*itemprop=["']name["'][^>]*content=["']([^"']*)["']/i)?.[1])
  return /^komiku$/i.test(name) ? '' : name
}

export function parseDetail(html: string, slug: string): SeriesDetail {
  const head = html.slice(Math.max(0, html.search(/id=["']Judul["']/i)))
  const title = text(head.match(/<h1\b[^>]*>([\s\S]*?)<\/h1>/i)?.[1]).replace(/^Komik\s+/i, '')
  const info: Record<string, string> = {}
  const table = html.match(/<table\b[^>]*class=["'][^"']*\binftable\b[^"']*["'][^>]*>([\s\S]*?)<\/table>/i)?.[1] ?? ''
  for (const row of table.matchAll(/<tr\b[^>]*>([\s\S]*?)<\/tr>/gi)) {
    const cells = [...row[1].matchAll(/<td\b[^>]*>([\s\S]*?)<\/td>/gi)].map(c => text(c[1]))
    if (cells.length >= 2) info[cells[0].replace(/\s*:$/, '').toLowerCase()] = cells[1]
  }
  const found = new Map<string, ChapterSummary>()
  for (const row of html.matchAll(/<tr\b[^>]*itemprop=["']itemListElement["'][^>]*>([\s\S]*?)<\/tr>/gi)) {
    const link = row[1].match(/<a\b([^>]*)>([\s\S]*?)<\/a>/i)
    const ch = link && chapterSlug(abs(attr(link[1], 'href')))
    if (!ch) continue
    found.set(ch, { id: cid(KEY, `${slug}:${ch}`), number: numberOf(ch), title: '', date: dateOf(text(row[1])) })
  }
  const chapters = [...found.values()].sort((a, b) => (parseFloat(b.number) || 0) - (parseFloat(a.number) || 0))
  if (!title && !chapters.length) throw new NotFoundError('Manga tidak ditemukan')
  const list = html.match(/<ul\b[^>]*class=["'][^"']*\bgenre\b[^"']*["'][^>]*>([\s\S]*?)<\/ul>/i)?.[1] ?? ''
  const genres = [...new Set([...list.matchAll(/<li\b[^>]*>([\s\S]*?)<\/li>/gi)].map(m => text(m[1])).filter(Boolean))]
  const og = html.match(/<meta\b[^>]*property=["']og:image["'][^>]*>/i)?.[0]
  const id = sid(KEY, slug)
  const synopsis = text(html.match(/<p\b[^>]*class=["'][^"']*\bdesc\b[^"']*["'][^>]*>([\s\S]*?)<\/p>/i)?.[1])
  const type = (info['jenis komik'] ?? info['tipe'] ?? '').toLowerCase()
  return {
    id, provider: KEY, title: title || slug, cover: abs(og && attr(og, 'content')), url: `${BASE}/manga/${slug}/`,
    type: type || null, status: statusOf(info['status'] ?? ''), genres, rating: null,
    chapterCount: chapters.length, latestChapter: chapters[0]?.number ?? null, sources: [{ provider: KEY, id }],
    synopsis,
    author: info['pengarang'] || info['komikus'] || info['penulis'] || info['author'] || parseAuthor(html), artist: '', year: null, chapters
  }
}

export function parseChapter(html: string, ref: string): ChapterContent {
  const [slug, ch] = splitOnce(ref)
  const start = html.search(/id=["']Baca_Komik["']/i)
  const images = start < 0 ? [] : [...new Set((html.slice(start).match(/<img\b[^>]*>/gi) ?? []).map(imgSrc).filter(u => /\/upload/i.test(u) && !/opening\.webp/i.test(u)))]
  if (!images.length) throw new UpstreamError('gambar chapter Komiku tidak ditemukan')
  let prev: string | null = null
  let next: string | null = null
  for (const m of html.matchAll(/<a\b([^>]*)>/gi)) {
    const target = chapterSlug(abs(attr(m[1], 'href')))
    if (!target || target === ch) continue
    const hint = `${attr(m[1], 'rel') ?? ''} ${attr(m[1], 'class') ?? ''} ${attr(m[1], 'aria-label') ?? ''}`.toLowerCase()
    if (/\bprev/.test(hint)) prev ??= cid(KEY, `${slug}:${target}`)
    else if (/\bnext\b/.test(hint)) next ??= cid(KEY, `${slug}:${target}`)
  }
  return { id: cid(KEY, ref), seriesId: sid(KEY, slug), number: numberOf(ch), images, prev, next, imageHeaders: imageHeaders() }
}

const imageHeaders = (): Record<string, string> => ({ 'user-agent': UA, referer: `${BASE}/`, accept: 'image/avif,image/webp,image/*,*/*;q=0.8' })

const ORDERBY = { latest: 'modified', popular: 'meta_value_num', rating: 'meta_value_num', az: 'title' } as const

async function list(page: number, params: Record<string, string>): Promise<SeriesSummary[]> {
  const path = params.s !== undefined ? '/' : '/manga/'
  return parseCards(await http(`${API}${path}${page > 1 ? `page/${page}/` : ''}?${new URLSearchParams(params)}`))
}

const browse = (o: BrowseOptions) => {
  if (o.q) return list(o.page, { post_type: 'manga', s: o.q })
  const params: Record<string, string> = { orderby: ORDERBY[o.sort] ?? 'modified' }
  if (o.genre) params.genre = o.genre
  if (o.type && ['manga', 'manhwa', 'manhua'].includes(o.type)) params.tipe = o.type
  if (o.status === 'ongoing') params.statusmanga = 'ongoing'
  if (o.status === 'completed') params.statusmanga = 'end'
  return list(o.page, params)
}

export function createKomiku(): ProviderAdapter {
  return {
    key: KEY,
    name: 'Komiku',
    baseUrl: BASE,
    search: (q, { page }) => list(page, { post_type: 'manga', s: q }),
    // Halaman 1: kalau API gagal atau kosong, pakai bagian "Terbaru" di beranda
    latest: async ({ page, limit }) => {
      let items: SeriesSummary[] = []
      let failure: unknown
      try {
        items = await list(page, { orderby: ORDERBY.latest })
      } catch (e) {
        failure = e
      }
      if (!items.length && page === 1) items = await http(`${BASE}/`).then(parseHomeLatest).catch(() => [])
      if (!items.length && failure) throw failure
      return items.slice(0, limit)
    },
    browse,
    catalog: ({ page }) => list(page, { orderby: ORDERBY.latest }),
    listGenres: async () => parseGenres(await http(`${BASE}/pustaka/`)),
    async detail(ref) {
      const d = parseDetail(await http(`${BASE}/manga/${pathSegment(ref)}/`), ref)
      // Kalau halaman detail tidak memuat penulis, ambil dari halaman chapter pertama
      const first = d.chapters[d.chapters.length - 1]
      if (!d.author && first) {
        const slug = splitOnce(first.id.slice(KEY.length + 1))[1]
        d.author = await http(`${BASE}/${pathSegment(slug)}/`).then(parseAuthor).catch(() => '')
      }
      return d
    },
    chapter: async ref => parseChapter(await http(`${BASE}/${pathSegment(splitOnce(ref)[1])}/`), ref),
    imageHeaders
  }
}
