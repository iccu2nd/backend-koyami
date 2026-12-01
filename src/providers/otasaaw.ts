import { NotFoundError, UpstreamError } from '../core/errors.js'
import { cid, compact, numOrNull, pathSegment, request, retry, sid } from '../core/util.js'
import type {
  ChapterContent,
  ChapterSummary,
  ProviderAdapter,
  SeriesDetail,
  SeriesStatus,
  SeriesSummary
} from '../core/types.js'

/**
 * Provider anime via proxy API otasaaw (sumber samehadaku).
 * Mapping ke kontrak komik backend:
 *   - Series  = anime
 *   - Chapter = episode
 *   - ChapterContent.images = daftar embed/stream URL (bukan gambar halaman)
 * Frontend pembaca komik tidak cocok untuk video; data tetap tersedia lewat API yang sama.
 */
const KEY = 'otasaaw'
const BASE = 'https://otasaaw.isaaw.web.id'
const SITE = 'https://v2.samehadaku.how'
const UA =
  'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36'
const HEADERS = {
  'user-agent': UA,
  accept: 'application/json, text/plain, */*',
  referer: `${BASE}/`
}

type Raw = Record<string, any>

const api = async (path: string, qs?: Record<string, string | number | undefined>): Promise<Raw> =>
  retry(async () => {
    const url = new URL(BASE + path)
    if (qs) {
      for (const [k, v] of Object.entries(qs)) {
        if (v !== undefined && v !== null && String(v) !== '') url.searchParams.set(k, String(v))
      }
    }
    const res = await request(url.toString(), { headers: HEADERS, timeoutMs: 15000 })
    const json: Raw = await res.json()
    if (json && typeof json === 'object' && json.status && json.status !== 'success') {
      throw new UpstreamError(String(json.message || json.error || 'API error'))
    }
    return json
  })

const itemsOf = (payload: Raw): Raw[] => {
  if (!payload) return []
  if (Array.isArray(payload)) return payload
  if (Array.isArray(payload.data)) return payload.data
  if (Array.isArray(payload.results)) return payload.results
  if (Array.isArray(payload.items)) return payload.items
  if (Array.isArray(payload.anime)) return payload.anime
  return []
}

const statusOf = (raw: unknown): SeriesStatus | null => {
  const s = String(raw ?? '')
    .trim()
    .toLowerCase()
  if (!s) return null
  if (/ongoing|currently airing|airing/.test(s)) return 'ongoing'
  if (/completed|finished|end|tamat/.test(s)) return 'completed'
  if (/hiatus|on hold/.test(s)) return 'hiatus'
  return null
}

const genreNames = (raw: unknown): string[] => {
  if (!raw) return []
  if (Array.isArray(raw)) {
    return compact(
      raw.map(g => {
        if (typeof g === 'string') return g.trim() || null
        if (g && typeof g === 'object') return String((g as Raw).name || (g as Raw).title || '').trim() || null
        return null
      })
    )
  }
  if (typeof raw === 'string') {
    return compact(
      raw
        .split(/[,|/\n]+/)
        .map(s => s.trim())
        .filter(Boolean)
    )
  }
  return []
}

/** Ambil slug anime yang stabil (bukan episodeSlug). */
const animeSlugOf = (item: Raw): string => {
  const candidates = [
    item.animeSlug,
    item.anime_slug,
    item.slug,
    typeof item.url === 'string' ? item.url.split('/').filter(Boolean).pop() : ''
  ]
  for (const c of candidates) {
    const s = String(c || '').trim()
    if (!s) continue
    // buang suffix -episode-N bila ada
    const cleaned = s.replace(/-episode-\d+$/i, '')
    if (cleaned) return cleaned
  }
  return ''
}

function toSummary(item: Raw): SeriesSummary | null {
  const slug = animeSlugOf(item)
  if (!slug) return null
  const title = String(item.title || item.name || item.judul || '').trim()
  if (!title) return null
  // Search kadang mengembalikan "Naruto Kecil Episode 220" — rapikan judul
  const cleanTitle = title.replace(/\s+Episode\s+\d+\s*$/i, '').trim() || title
  const cover = String(item.thumbnail || item.poster || item.image || item.cover || '').trim()
  const url = String(item.url || `${SITE}/anime/${encodeURIComponent(slug)}/`).trim()
  const episode = item.episode ?? item.latest_episode ?? item.ep
  const metaStatus = item.metadata?.status ?? item.status
  const typeRaw = item.metadata?.type ?? item.type ?? null
  const type =
    typeRaw != null
      ? String(typeRaw)
          .split(/[\n,]/)[0]
          .trim()
          .toLowerCase() || null
      : 'tv'

  const id = sid(KEY, slug)
  return {
    id,
    provider: KEY,
    title: cleanTitle,
    cover,
    url: url.includes('/anime/') ? url : `${SITE}/anime/${encodeURIComponent(slug)}/`,
    type,
    status: statusOf(metaStatus),
    genres: genreNames(item.genres || item.genre),
    rating: numOrNull(
      typeof item.score === 'string' ? String(item.score).replace(/[^\d.]/g, '') : item.score ?? item.rating
    ),
    chapterCount: numOrNull(item.totalEpisodes ?? item.metadata?.totalEpisode),
    latestChapter: episode != null && String(episode).trim() !== '' ? String(episode).trim() : null,
    sources: [{ provider: KEY, id }]
  }
}

function toChapters(episodes: Raw[], animeSlug: string): ChapterSummary[] {
  const list = Array.isArray(episodes) ? episodes : []
  return compact(
    list.map(ep => {
      if (!ep || typeof ep !== 'object') return null
      const epSlug = String(ep.slug || ep.episodeSlug || ep.episode_slug || '').trim()
      if (!epSlug) return null
      const number = String(ep.episode ?? ep.episode_number ?? ep.number ?? '').trim()
      const title = String(ep.title || ep.name || (number ? `Episode ${number}` : '')).trim()
      return {
        id: cid(KEY, epSlug),
        number: number || epSlug.replace(/^.*-episode-/i, '') || '',
        title: title || `Episode ${number}`,
        date: ep.date || ep.releasedOn || ep.release_date || null
      }
    })
  ).sort((a, b) => {
    const na = parseFloat(a.number)
    const nb = parseFloat(b.number)
    if (Number.isFinite(na) && Number.isFinite(nb)) return nb - na
    return b.number.localeCompare(a.number, undefined, { numeric: true })
  })
}

/** Kumpulkan embed streaming + (opsional) link download sebagai "images". */
function collectMediaUrls(ep: Raw): string[] {
  const urls: string[] = []
  const seen = new Set<string>()
  const push = (u: unknown) => {
    const s = String(u || '').trim()
    if (!s || !/^https?:\/\//i.test(s) || seen.has(s)) return
    // skip halaman situs sendiri
    if (/otasaaw\.isaaw\.web\.id|samehadaku\.how\/[^/]+-episode-/i.test(s) && !/embed|video\.g\?|mega\.nz\/embed/i.test(s))
      return
    seen.add(s)
    urls.push(s)
  }

  for (const s of ep.streamingServers || []) {
    if (!s || typeof s !== 'object') continue
    push((s as Raw).embedUrl || (s as Raw).embed_url || (s as Raw).url)
  }

  // downloads: format → qualities → servers
  for (const block of ep.downloads || []) {
    if (!block || typeof block !== 'object') continue
    const qualities = (block as Raw).qualities
    if (!Array.isArray(qualities)) continue
    for (const q of qualities) {
      if (!q || typeof q !== 'object') continue
      const servers = (q as Raw).servers || (q as Raw).links || []
      if (Array.isArray(servers)) {
        for (const srv of servers) {
          if (!srv || typeof srv !== 'object') continue
          push((srv as Raw).url || (srv as Raw).link)
        }
      }
      push((q as Raw).url)
    }
  }

  // fallback struktur scraper lama
  for (const key of ['streams', 'sources', 'mirrors', 'servers'] as const) {
    const arr = ep[key]
    if (!Array.isArray(arr)) continue
    for (const s of arr) {
      if (typeof s === 'string') push(s)
      else if (s && typeof s === 'object') push((s as Raw).url || (s as Raw).embedUrl || (s as Raw).link)
    }
  }

  return urls
}

export function createOtasaaw(): ProviderAdapter {
  return {
    key: KEY,
    name: 'Otasaaw',
    baseUrl: SITE,

    async search(query, { page, limit }) {
      const json = await api('/api/search', { q: query, page })
      const items = itemsOf(json)
        .map(toSummary)
        .filter((x): x is SeriesSummary => !!x)
      // dedupe by slug (search sering mengulang judul per episode)
      const seen = new Set<string>()
      const unique: SeriesSummary[] = []
      for (const it of items) {
        const ref = it.sources[0]?.id ?? it.id
        if (seen.has(ref)) continue
        seen.add(ref)
        unique.push(it)
        if (unique.length >= limit) break
      }
      return unique
    },

    async latest({ page, limit }) {
      const json = await api('/api/latest', { page })
      const items = itemsOf(json)
        .map(toSummary)
        .filter((x): x is SeriesSummary => !!x)
      // latest = update episode; dedupe anime
      const seen = new Set<string>()
      const unique: SeriesSummary[] = []
      for (const it of items) {
        const ref = it.sources[0]?.id ?? it.id
        if (seen.has(ref)) continue
        seen.add(ref)
        unique.push(it)
        if (unique.length >= limit) break
      }
      return unique
    },

    /** Katalog populer sebagai proxy "catalog" (API tidak punya full catalog paged). */
    async catalog({ page, size }) {
      if (page > 1) return []
      const json = await api('/api/top')
      return itemsOf(json)
        .map(toSummary)
        .filter((x): x is SeriesSummary => !!x)
        .slice(0, size)
    },

    async detail(ref): Promise<SeriesDetail> {
      const slug = pathSegment(ref)
      const json = await api(`/api/anime/${slug}`)
      if (!json || json.status === 'error' || (!json.title && !json.slug)) {
        throw new NotFoundError('Anime tidak ditemukan')
      }
      const base = toSummary({ ...json, slug: json.slug || slug })
      if (!base) throw new NotFoundError('Anime tidak ditemukan')

      const meta = (json.metadata && typeof json.metadata === 'object' ? json.metadata : {}) as Raw
      const chapters = toChapters(json.episodes || [], slug)
      const status = statusOf(meta.status) ?? base.status
      const type = meta.type ? String(meta.type).trim().toLowerCase() : base.type

      return {
        ...base,
        type,
        status,
        genres: genreNames(json.genres).length ? genreNames(json.genres) : base.genres,
        chapterCount: chapters.length || numOrNull(meta.totalEpisode) || base.chapterCount,
        latestChapter: chapters[0]?.number ?? base.latestChapter,
        synopsis: String(json.synopsis || json.sinopsis || json.description || '').trim(),
        author: String(meta.studio || meta.producers || '').trim(),
        artist: String(meta.source || '').trim(),
        year: (() => {
          const rel = String(meta.released || meta.season || '')
          const m = rel.match(/(20\d{2}|19\d{2})/)
          return m ? Number(m[1]) : null
        })(),
        chapters
      }
    },

    async chapter(ref): Promise<ChapterContent> {
      const epSlug = pathSegment(ref)
      const json = await api(`/api/episode/${epSlug}`)
      if (!json || (!json.slug && !json.title && !json.streamingServers && !json.downloads)) {
        throw new NotFoundError('Episode tidak ditemukan')
      }

      const animeSlug = String(json.animeSlug || json.anime_slug || '').trim() || null
      const number = String(json.episode ?? json.episode_number ?? '').trim()
      const nav = (json.navigation && typeof json.navigation === 'object' ? json.navigation : {}) as Raw
      const prevSlug = nav.prevEpisodeSlug || json.prev_episode || null
      const nextSlug = nav.nextEpisodeSlug || json.next_episode || null

      const media = collectMediaUrls(json)
      if (!media.length && json.url) {
        // fallback: setidaknya halaman episode
        media.push(String(json.url))
      }

      return {
        id: cid(KEY, epSlug),
        seriesId: animeSlug ? sid(KEY, animeSlug) : null,
        number: number || epSlug.replace(/^.*-episode-/i, '') || '',
        images: media,
        prev: prevSlug ? cid(KEY, String(prevSlug)) : null,
        next: nextSlug ? cid(KEY, String(nextSlug)) : null,
        imageHeaders: this.imageHeaders()
      }
    },

    imageHeaders: () => ({
      'user-agent': UA,
      referer: `${SITE}/`,
      origin: SITE
    })
  }
}
