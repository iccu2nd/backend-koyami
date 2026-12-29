import { NotFoundError } from '../core/errors.js'
import { pathSegment, request, retry } from '../core/util.js'

const BASE = (process.env.KANZENIN_BASE || 'https://kanzenin.info').replace(/\/+$/, '')
const UA = 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36'
const HEADERS = { 'user-agent': UA, 'accept-language': 'id-ID,id;q=0.9', referer: `${BASE}/` }

export const imageHeaders = () => ({ 'user-agent': UA, referer: `${BASE}/` })

export interface Card { slug: string; title: string; cover: string }
export interface Chapter { id: string; number: string; title: string }
export interface Detail extends Card { synopsis: string; genres: string[]; type: string | null; chapters: Chapter[] }

const decode = (s: string) =>
  s
    .replace(/&#0*(\d+);/g, (_, n) => String.fromCodePoint(Number(n)))
    .replace(/&#x([0-9a-f]+);/gi, (_, h) => String.fromCodePoint(parseInt(h, 16)))
    .replace(/&nbsp;/g, ' ')
    .replace(/&apos;/g, "'")
    .replace(/&quot;/g, '"')
    .replace(/&amp;/g, '&')
const text = (s: string) => decode(s.replace(/<[^>]+>/g, ' ')).replace(/\s+/g, ' ').trim()
const attr = (tag: string, name: string) => tag.match(new RegExp(`\\s${name}\\s*=\\s*(?:"([^"]*)"|'([^']*)')`, 'i'))?.slice(1).find(v => v !== undefined)

const abs = (href?: string) => {
  if (!href || href.startsWith('data:')) return ''
  try {
    const u = new URL(decode(href).trim(), `${BASE}/`)
    return /^https?:$/.test(u.protocol) ? u.href : ''
  } catch {
    return ''
  }
}
const imgSrc = (tag: string) => abs(attr(tag, 'data-src') || attr(tag, 'src') || attr(tag, 'srcset')?.split(',')[0]?.trim().split(/\s+/)[0])

const anchors = (html: string) => [...html.matchAll(/<a\b([^>]*)>([\s\S]*?)<\/a>/gi)].map(m => ({ href: abs(attr(m[1]!, 'href') ? attr(m[1]!, 'href') : undefined), inner: m[2]! }))
const slugOf = (url: string) => url.match(/\/manga\/([^/?#]+)\/?$/)?.[1] ?? null

export function parseCards(html: string): Card[] {
  const out = new Map<string, Card>()
  for (const a of anchors(html)) {
    const slug = slugOf(a.href)
    const img = a.inner.match(/<img\b[^>]*>/i)?.[0]
    if (!slug || !img) continue
    const cover = imgSrc(img)
    if (cover) out.set(slug, { slug, cover, title: decode(attr(img, 'alt') ?? '').trim() || text(a.inner) || slug.replace(/-/g, ' ') })
  }
  return [...out.values()]
}

export function parseDetail(slug: string, html: string): Detail {
  // Hanya genre milik seri ini; daftar genre di sidebar/menu sengaja diabaikan.
  const box = html.match(/<(div|span)\b[^>]*class=["'][^"']*\b(?:mgen|seriestugenre|genres-content)\b[^"']*["'][^>]*>([\s\S]*?)<\/\1>/i)?.[2] ?? ''
  const genres = [...new Set(anchors(box).map(a => text(a.inner)).filter(Boolean))]
  const type = html.match(/\b(?:Type|Tipe)\b(?:\s|:|<[^>]+>){1,12}(Manhwa|Manhua|Manga|Doujinshi|Doujin|One-?shot)\b/i)?.[1] ?? null

  const chapters = new Map<string, Chapter>()
  for (const a of anchors(html)) {
    const m = a.href.match(/\/([^/?#]+-chapter-([\d.-]+))\/?$/)
    if (m) chapters.set(m[1]!, { id: m[1]!, number: m[2]!.replace(/-/g, '.'), title: `Chapter ${m[2]!.replace(/-/g, '.')}` })
  }

  const cover = [...html.matchAll(/<img\b[^>]*>/gi)].map(m => imgSrc(m[0])).find(u => /wp-content\/uploads/.test(u) && !/logo|light/i.test(u)) ?? ''
  const meta = [...html.matchAll(/<meta\b[^>]*>/gi)].map(m => m[0]).find(t => attr(t, 'name') === 'description')
  const body = html.match(/<div\b[^>]*class=["'][^"']*\bentry-content\b[^"']*["'][^>]*>([\s\S]*?)<\/div>/i)?.[1] ?? ''

  return {
    slug,
    title: text(html.match(/<h1\b[^>]*>([\s\S]*?)<\/h1>/i)?.[1] ?? '') || slug,
    cover,
    synopsis: `${decode((meta && attr(meta, 'content')) ?? '')} ${text(body)}`.trim(),
    genres,
    type,
    chapters: [...chapters.values()].sort((a, b) => (parseFloat(b.number) || 0) - (parseFloat(a.number) || 0))
  }
}

export function parseImages(html: string): string[] {
  const all = [...html.matchAll(/<img\b[^>]*>/gi)]
    .map(m => imgSrc(m[0]))
    .filter(u => /manga-images|wp-content\/uploads/.test(u) && /\.(jpe?g|png|webp)/i.test(u) && !/logo|light/i.test(u))
  const unique = [...new Set(all)]
  const pages = unique.filter(u => u.includes('manga-images'))
  return pages.length ? pages : unique
}

const html = (path: string) => retry(async () => (await request(BASE + path, { headers: HEADERS, timeoutMs: 12_000 })).text())

export const source = {
  async list(o: { page: number; q?: string }): Promise<Card[]> {
    const page = o.page > 1 ? `page/${o.page}/` : ''
    return parseCards(await html(o.q ? `/${page}?s=${encodeURIComponent(o.q)}&post_type=wp-manga` : `/manga/${page}`))
  },
  async detail(slug: string): Promise<Detail> {
    return parseDetail(slug, await html(`/manga/${pathSegment(slug)}/`))
  },
  async images(chapterSlug: string): Promise<string[]> {
    const images = parseImages(await html(`/${pathSegment(chapterSlug)}/`))
    if (!images.length) throw new NotFoundError('Gambar chapter kosong')
    return images
  }
}
export type AdultSource = typeof source
