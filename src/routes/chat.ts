import type { FastifyPluginAsync } from 'fastify'
import type { AuthService } from '../services/auth.js'
import type { ChatService } from '../services/chat.js'
import type { GiveawayService } from '../services/giveaways.js'
import { assertNotMuted } from './comments.js'

const limit = (max: number) => ({ rateLimit: { max, timeWindow: '1 minute' } })

export const chatRoutes: FastifyPluginAsync<{ auth: AuthService; chat: ChatService; giveaways: GiveawayService }> = async (app, { auth, chat, giveaways }) => {
  app.get(
    '/chat',
    {
      schema: { tags: ['chat'], summary: 'Global Chat: 200 pesan terakhir (lama → baru). Publik — tamu boleh membaca.' },
      config: limit(240)
    },
    async (_req, reply) => {
      void reply.header('cache-control', 'no-store')
      void giveaways.sweepSoon().catch(() => {})
      return { data: await chat.list() }
    }
  )

  app.post(
    '/chat',
    {
      schema: { tags: ['chat'], summary: 'Kirim pesan ke Global Chat (1–500 karakter; `replyTo` = id pesan yang dibalas, opsional; `stickerId` = stiker dari `GET /stickers`, teks boleh kosong bila ada stiker) — wajib login. Pesan lama di luar 200 terakhir dihapus otomatis.', body: { type: 'object', properties: { body: { type: 'string', maxLength: 2000, default: '' }, replyTo: { type: 'integer', minimum: 1, nullable: true }, stickerId: { type: 'integer', minimum: 1, nullable: true } } } },
      config: limit(40)
    },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      assertNotMuted(user)
      void reply.header('cache-control', 'no-store')
      const b = req.body as { body?: string; replyTo?: number | null; stickerId?: number | null }
      return { data: await chat.add(user.id, b.body ?? '', b.replyTo, b.stickerId) }
    }
  )

  app.get(
    '/chat/pin',
    { schema: { tags: ['chat'], summary: 'Pesan yang disematkan di Global Chat (`null` bila tidak ada). Publik.' }, config: limit(240) },
    async (_req, reply) => {
      void reply.header('cache-control', 'no-store')
      return { data: await chat.getPin() }
    }
  )

  app.put(
    '/chat/:id/pin',
    { schema: { tags: ['chat'], summary: 'Sematkan pesan (menggantikan yang lama) — hanya owner', params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } } }, config: limit(30) },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'no-store')
      return { data: await chat.pin(user.id, user.isOwner, (req.params as { id: number }).id) }
    }
  )

  app.delete(
    '/chat/pin',
    { schema: { tags: ['chat'], summary: 'Lepas pesan tersemat — hanya owner' }, config: limit(30) },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      await chat.unpin(user.isOwner)
      void reply.header('cache-control', 'no-store')
      return { data: { ok: true } }
    }
  )

  app.post(
    '/chat/:id/report',
    { schema: { tags: ['chat'], summary: 'Laporkan pesan orang lain — wajib login', params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } } }, config: limit(20) },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      await chat.report(user.id, (req.params as { id: number }).id)
      void reply.header('cache-control', 'no-store')
      return { data: { ok: true } }
    }
  )

  app.delete(
    '/chat/:id',
    { schema: { tags: ['chat'], summary: 'Hapus pesan sendiri (owner: pesan siapa pun)', params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } } }, config: limit(30) },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      await chat.remove(user.id, user.isOwner, (req.params as { id: number }).id)
      void reply.header('cache-control', 'no-store')
      return { data: { ok: true } }
    }
  )
}
