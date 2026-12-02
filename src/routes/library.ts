import type { FastifyPluginAsync } from 'fastify'
import type { AuthService } from '../services/auth.js'
import type { LibraryService } from '../services/library.js'

export const libraryRoutes: FastifyPluginAsync<{ auth: AuthService; library: LibraryService }> = async (app, { auth, library }) => {
  app.post(
    '/library/sync',
    {
      schema: {
        tags: ['reading'],
        summary: 'Sinkronkan pustaka (bookmark + chapter dibaca) lintas perangkat — wajib login',
        description:
          'Kirim perubahan lokal di `entries` (maks. 200) dan `since` (kursor `now` dari sinkronisasi sebelumnya, 0 untuk semua). Balasan: entri yang berubah sejak `since`. Bila `hasMore`, ulangi dengan `since` = `now` dan `entries` kosong. Penggabungan: bookmark mengikuti perubahan terbaru, chapter dibaca digabung.',
        body: {
          type: 'object',
          properties: {
            since: { type: 'integer', minimum: 0, default: 0 },
            entries: { type: 'array', maxItems: 200, items: { type: 'object' }, default: [] }
          }
        }
      },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      const b = req.body as { since?: number; entries?: unknown[] }
      void reply.header('cache-control', 'no-store')
      return { data: await library.sync(user.id, b.since ?? 0, b.entries ?? []) }
    }
  )

  const nameBody = { type: 'object', required: ['name'], properties: { name: { type: 'string', maxLength: 60 } } }
  const idParams = { type: 'object', required: ['id'], properties: { id: { type: 'string', maxLength: 40 } } }
  const rate = { rateLimit: { max: 60, timeWindow: '1 minute' } }

  app.get(
    '/library/folders',
    { schema: { tags: ['reading'], summary: 'Daftar folder bookmark milik akun — wajib login' }, config: rate },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'no-store')
      return { data: { folders: await library.folders(user.id) } }
    }
  )

  app.post(
    '/library/folders',
    { schema: { tags: ['reading'], summary: 'Buat folder bookmark (maks. 30, nama unik) — wajib login', body: nameBody }, config: rate },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'no-store')
      return { data: await library.createFolder(user.id, (req.body as { name: string }).name) }
    }
  )

  app.patch(
    '/library/folders/:id',
    { schema: { tags: ['reading'], summary: 'Ubah nama folder bookmark — wajib login', params: idParams, body: nameBody }, config: rate },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'no-store')
      return { data: await library.renameFolder(user.id, (req.params as { id: string }).id, (req.body as { name: string }).name) }
    }
  )

  app.delete(
    '/library/folders/:id',
    {
      schema: {
        tags: ['reading'],
        summary: 'Hapus folder bookmark — wajib login',
        description: 'Komik di dalam folder tidak ikut terhapus; bookmark-nya kembali ke "Tanpa Folder".',
        params: idParams
      },
      config: rate
    },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'no-store')
      return { data: await library.deleteFolder(user.id, (req.params as { id: string }).id) }
    }
  )
}
