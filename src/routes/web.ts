import { readFile } from 'node:fs/promises'
import type { FastifyPluginAsync } from 'fastify'
import { NotFoundError } from '../core/errors.js'
import type { ScraperService } from '../services/scraper.js'

const PUBLIC = new URL('../../public/', import.meta.url)
const FILES = [['/', 'index.html', 'text/html'], ['/web.js', 'web.js', 'text/javascript'], ['/web.css', 'web.css', 'text/css']] as const

export const webRoutes: FastifyPluginAsync<{ svc: ScraperService }> = async (app, { svc }) => {
  // Di Vercel folder public/ disajikan langsung; rute ini untuk Docker/VPS.
  for (const [url, file, type] of FILES) {
    app.get(url, {
      schema: { hide: true },
      // Tombol Google butuh popup dan referrer; header global lebih ketat.
      onSend: async (_req, reply, payload) => {
        reply.header('cross-origin-opener-policy', 'same-origin-allow-popups')
        reply.header('referrer-policy', 'strict-origin-when-cross-origin')
        return payload
      }
    }, async (_req, reply) =>
      reply.type(`${type}; charset=utf-8`).send(await readFile(new URL(file, PUBLIC))))
  }

  // Cadangan kalau CDN menolak hotlink dari browser. URL gambar hanya dari scraper, bukan dari klien.
  app.get<{ Params: { id: string; n: string } }>(
    '/v1/web/img/:id/:n',
    { schema: { hide: true }, config: { rateLimit: { max: 600, timeWindow: '1 minute' } } },
    async (req, reply) => {
      const { data } = await svc.chapter(req.params.id)
      const url = data.images[Number(req.params.n)]
      if (!url) throw new NotFoundError('Gambar tidak ada')
      const res = await fetch(url, { headers: data.imageHeaders, signal: AbortSignal.timeout(15_000) })
      const type = res.headers.get('content-type') ?? ''
      if (!res.ok || !type.startsWith('image/')) throw new NotFoundError('Gambar gagal diambil')
      return reply
        .header('cache-control', 'public, max-age=86400, s-maxage=604800')
        .type(type)
        .send(Buffer.from(await res.arrayBuffer()))
    }
  )
}
