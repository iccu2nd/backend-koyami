import type { FastifyPluginAsync } from 'fastify'
import type { AuthService } from '../services/auth.js'
import type { ReadingService } from '../services/reading.js'

const limit = (max: number) => ({ rateLimit: { max, timeWindow: '1 minute' } })

export const readingRoutes: FastifyPluginAsync<{ auth: AuthService; reading: ReadingService }> = async (app, { auth, reading }) => {
  app.put(
    '/reading',
    {
      schema: {
        tags: ['reading'],
        summary: 'Laporkan chapter terakhir yang dibaca sebuah seri (ditimpa) — wajib login',
        description: 'Satu baris per seri. Judul/cover yang tampil di profil diambil dari katalog server; `title` hanya cadangan.',
        body: {
          type: 'object',
          required: ['seriesId', 'chapterId', 'chapterNumber'],
          properties: {
            seriesId: { type: 'string', maxLength: 330 },
            chapterId: { type: 'string', maxLength: 330 },
            chapterNumber: { type: 'string', maxLength: 60 },
            chaptersRead: { type: 'integer', minimum: 0, maximum: 1_000_000 },
            title: { type: 'string', maxLength: 400 }
          }
        }
      },
      config: limit(120)
    },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      await reading.report(user.id, req.body as Record<string, unknown>)
      void reply.header('cache-control', 'no-store')
      return { data: { ok: true } }
    }
  )

  app.get(
    '/users/:id/reading',
    {
      schema: {
        tags: ['reading'],
        summary: 'Komik yang dibaca seorang pengguna (publik, terbaru dulu)',
        description: 'Tiap item memuat chapter terakhir dan jumlah chapter dibaca. Paginasi: kirim `before` = `readAt` item terakhir yang sudah dimuat.',
        params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } },
        querystring: { type: 'object', properties: { limit: { type: 'integer', minimum: 1, maximum: 50, default: 30 }, before: { type: 'integer', minimum: 1 }, asPublic: { type: 'boolean' } } }
      },
      config: limit(90)
    },
    async (req, reply) => {
      const q = req.query as { limit?: number; before?: number; asPublic?: boolean }
      void reply.header('cache-control', 'no-store')
      const id = (req.params as { id: number }).id
      // asPublic = pratinjau profil: perlakukan pemilik seperti pengunjung (daftar yang disembunyikan tetap kosong)
      const own = !q.asPublic && req.headers.authorization ? await auth.me(req.headers.authorization).then(u => u.id === id).catch(() => false) : false
      return { data: await reading.list(id, q.limit ?? 30, q.before, own) }
    }
  )
  app.put(
    '/favorites',
    {
      schema: { tags: ['reading'], summary: 'Tambah/hapus favorit — wajib login', body: { type: 'object', required: ['seriesId', 'on'], properties: { seriesId: { type: 'string', maxLength: 330 }, on: { type: 'boolean' } } } },
      config: limit(60)
    },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      const b = req.body as { seriesId: string; on: boolean }
      await reading.setFavorite(user.id, b.seriesId, b.on)
      void reply.header('cache-control', 'no-store')
      return { data: { ok: true } }
    }
  )
  app.get('/favorites', { schema: { tags: ['reading'], summary: 'Favorit milik akun — wajib login' }, config: limit(90) }, async (req, reply) => {
    const user = await auth.me(req.headers.authorization)
    void reply.header('cache-control', 'no-store')
    return { data: await reading.favorites(user.id, true) }
  })
  app.get(
    '/users/:id/favorites',
    { schema: { tags: ['reading'], summary: 'Favorit seorang pengguna (publik)', params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } } }, config: limit(90) },
    async (req, reply) => {
      void reply.header('cache-control', 'no-store')
      return { data: await reading.favorites((req.params as { id: number }).id) }
    }
  )
}
