import { createHash } from 'node:crypto'
import type { FastifyPluginAsync } from 'fastify'
import type { StickerService } from '../services/stickers.js'

/** Katalog stiker (publik, hanya URL). ETag + cache singkat: buka panel stiker berulang kali nyaris tanpa trafik. */
export const stickerRoutes: FastifyPluginAsync<{ stickers: StickerService }> = async (app, { stickers }) => {
  app.get(
    '/stickers',
    { schema: { tags: ['comments'], summary: 'Daftar stiker komentar (terbaru dulu): `[{ id, url }]`' }, config: { rateLimit: { max: 90, timeWindow: '1 minute' } } },
    async (req, reply) => {
      const items = await stickers.list()
      const etag = `W/"${createHash('sha1').update(items.map(i => i.id).join(',')).digest('base64url').slice(0, 16)}"`
      void reply.header('etag', etag).header('cache-control', 'public, max-age=30, stale-while-revalidate=300')
      if (req.headers['if-none-match'] === etag) return reply.code(304).send()
      return { data: items }
    }
  )
}
