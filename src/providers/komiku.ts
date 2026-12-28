import { NotFoundError, TimeoutError, UpstreamError } from '../core/errors.js'
import { cid, pathSegment, sid, splitOnce } from '../core/util.js'
import type { BrowseOptions, ChapterContent, ChapterSummary, ProviderAdapter, SeriesDetail, SeriesStatus, SeriesSummary } from '../core/types.js'

const KEY = 'komiku'
const BASE = (process.env.KOMIKU_BASE || 'https://komiku.to').replace(/\/+$/, '')
const LEGACY = 'https://komiku.org'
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
const abs = (href: string | undefined, base = LEGACY): string => {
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
      headers: { 'user-agent': UA, 'accept-language': 'id-ID,id;q=0.9,en;q=0.8', referer: `${url.startsWith(BASE) ? BASE : LEGACY}/`, ...(url.startsWith(API) ? { origin: LEGACY } : {}) }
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
      id, provider: KEY, title, cover: img ? imgSrc(img) : '', url: `${BASE}/manga/${slug}`,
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
      id, provider: KEY, title, cover: img ? imgSrc(img) : '', url: `${BASE}/manga/${slug}`,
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

type Json = Record<string, any>

export function hydrate(data: unknown[]): any {
  const seen = new Map<number, any>()
  const read = (i: number): any => {
    if (i < 0) return undefined
    if (seen.has(i)) return seen.get(i)
    const v = data[i]
    if (v === null || typeof v !== 'object') return v
    if (Array.isArray(v) && typeof v[0] === 'string') return v[1]
    const out: any = Array.isArray(v) ? [] : {}
    seen.set(i, out)
    for (const [k, x] of Object.entries(v)) out[k] = read(x as number)
    return out
  }
  return read(0)
}

export function pageData(body: string, key: string): Json {
  let nodes: { data?: unknown[] }[] = []
  try {
    nodes = JSON.parse(body.split('\n')[0]).nodes ?? []
  } catch {
    throw new UpstreamError('data Komiku bukan JSON')
  }
  for (const node of nodes) {
    const d = node?.data && hydrate(node.data)
    if (d?.[key]) return d
  }
  throw new NotFoundError('Data Komiku tidak ditemukan')
}

const chapterKey = (slug: string, n: unknown) => `${slug}-chapter-${String(n).replace('.', '-')}`

export function parseDetail(comic: Json, list: Json[], slug: string): SeriesDetail {
  const chapters: ChapterSummary[] = list
    .map(c => ({ id: cid(KEY, `${slug}:${chapterKey(slug, c.number)}`), number: String(c.number), title: '', date: c.published_at ?? null }))
    .sort((a, b) => parseFloat(b.number) - parseFloat(a.number))
  const id = sid(KEY, slug)
  const variants = Object.entries<string>(comic.thumbnail?.variants ?? {}).sort((a, b) => parseInt(b[0].slice(1)) - parseInt(a[0].slice(1)))
  const type = String(comic.terms?.type?.[0]?.slug ?? comic.type?.slug ?? '').toLowerCase()
  return {
    id, provider: KEY, title: comic.title || slug, cover: variants[0]?.[1] ?? '', url: `${BASE}/manga/${slug}`,
    type: type || null, status: statusOf(comic.status?.slug ?? ''), genres: (comic.genres ?? []).map((g: Json) => g.name), rating: comic.stats?.rating_avg ?? null,
    chapterCount: chapters.length, latestChapter: chapters[0]?.number ?? null, sources: [{ provider: KEY, id }],
    synopsis: text(comic.synopsis), author: comic.creator?.name ?? comic.creator?.display_name ?? '', artist: '', year: null, chapters
  }
}

export function parseChapter(data: Json, ref: string): ChapterContent {
  const [slug] = splitOnce(ref)
  const images: string[] = (data.pages?.pages ?? []).map((p: Json) => p.src).filter(Boolean)
  if (!images.length) throw new UpstreamError(data.gated || data.locked ? 'chapter Komiku terkunci' : 'gambar chapter Komiku tidak ditemukan')
  const link = (c: Json | null | undefined) => (c ? cid(KEY, `${slug}:${chapterKey(slug, c.number)}`) : null)
  return { id: cid(KEY, ref), seriesId: sid(KEY, slug), number: String(data.chapter.number), images, prev: link(data.chapter.prev), next: link(data.chapter.next), imageHeaders: imageHeaders() }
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
      if (!items.length && page === 1) items = await http(`${LEGACY}/`).then(parseHomeLatest).catch(() => [])
      if (!items.length && failure) throw failure
      return items.slice(0, limit)
    },
    browse,
    catalog: ({ page }) => list(page, { orderby: ORDERBY.latest }),
    listGenres: async () => parseGenres(await http(`${LEGACY}/pustaka/`)),
    async detail(ref) {
      const slug = pathSegment(ref)
      const [page, list] = await Promise.all([http(`${BASE}/manga/${slug}/__data.json`), http(`${BASE}/api/comics/${slug}/chapters`)])
      let chapters: Json[] = []
      try {
        chapters = JSON.parse(list).chapters ?? []
      } catch {
        throw new UpstreamError('daftar chapter Komiku bukan JSON')
      }
      return parseDetail(pageData(page, 'comic').comic, chapters, ref)
    },
    chapter: async ref => {
      const [slug] = splitOnce(ref)
      return parseChapter(pageData(await http(`${BASE}/${pathSegment(`${slug}-chapter-${Number(numberOf(splitOnce(ref)[1]))}`)}/__data.json`), 'chapter'), ref)
    },
    imageHeaders
  }
}
