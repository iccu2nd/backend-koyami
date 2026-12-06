import type { FastifyPluginAsync } from 'fastify'
import type { AuthService } from '../services/auth.js'
import type { FriendService } from '../services/friends.js'

export const friendRoutes: FastifyPluginAsync<{ auth: AuthService; friends: FriendService }> = async (app, { auth, friends }) => {
  const params = { type: 'object', required: ['id'], properties: { id: { type: 'integer', minimum: 1, maximum: 2147483647 } } }

  app.get('/friends', { schema: { tags: ['friends'], summary: 'Daftar teman & permintaan masuk' }, config: { rateLimit: { max: 60, timeWindow: '1 minute' } } }, async (req, reply) => {
    const me = await auth.me(req.headers.authorization)
    void reply.header('cache-control', 'private, no-store')
    return { data: await friends.list(me.id) }
  })

  for (const [method, summary, max] of [['GET', 'Status pertemanan', 60], ['POST', 'Kirim atau terima permintaan', 20], ['DELETE', 'Batalkan, tolak, atau hapus teman', 30]] as const) {
    app.route({
      method,
      url: '/friends/:id',
      schema: { tags: ['friends'], summary, params },
      config: { rateLimit: { max, timeWindow: '1 minute' } },
      handler: async (req, reply) => {
        const me = await auth.me(req.headers.authorization)
        const id = Number((req.params as { id: number }).id)
        void reply.header('cache-control', 'private, no-store')
        return { data: await (method === 'GET' ? friends.state(me.id, id) : method === 'POST' ? friends.add(me.id, id) : friends.remove(me.id, id)) }
      }
    })
  }

  app.post(
    '/users/:id/report',
    {
      schema: { tags: ['friends'], summary: 'Laporkan pengguna (spam, harassment, inappropriate, impersonation, other) — wajib login', params, body: { type: 'object', properties: { reason: { type: 'string', maxLength: 40, default: 'other' } } } },
      config: { rateLimit: { max: 10, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      const id = Number((req.params as { id: number }).id)
      await friends.reportUser(me.id, id, (req.body as { reason?: string } | undefined)?.reason)
      void reply.header('cache-control', 'private, no-store')
      return { data: { ok: true } }
    }
  )

  app.get(
    '/friends/:id/messages',
    { schema: { tags: ['friends'], summary: 'Pesan pribadi dengan teman', params, querystring: { type: 'object', properties: { after: { type: 'integer', minimum: 0 }, before: { type: 'integer', minimum: 0 } } } }, config: { rateLimit: { max: 120, timeWindow: '1 minute' } } },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      const q = req.query as { after?: number; before?: number }
      void reply.header('cache-control', 'private, no-store')
      return { data: await friends.messages(me.id, Number((req.params as { id: number }).id), q.after, q.before) }
    }
  )

  app.delete(
    '/friends/:id/messages/:messageId',
    {
      schema: {
        tags: ['friends'],
        summary: 'Hapus pesan milikmu sendiri di chat pribadi (hilang untuk kedua pihak)',
        params: { type: 'object', required: ['id', 'messageId'], properties: { id: { type: 'integer', minimum: 1, maximum: 2147483647 }, messageId: { type: 'integer', minimum: 1 } } }
      },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      const p = req.params as { id: number; messageId: number }
      await friends.removeMessage(me.id, Number(p.id), Number(p.messageId))
      void reply.header('cache-control', 'private, no-store')
      return { data: { ok: true } }
    }
  )

  app.get(
    '/friends/:id/read',
    { schema: { tags: ['friends'], summary: 'Id pesan terakhirmu yang sudah dibaca teman', params }, config: { rateLimit: { max: 120, timeWindow: '1 minute' } } },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'private, no-store')
      return { data: { readUpTo: await friends.readUpTo(me.id, Number((req.params as { id: number }).id)) } }
    }
  )

  app.post(
    '/friends/:id/messages',
    { schema: { tags: ['friends'], summary: 'Kirim pesan ke teman (1–500 karakter; `stickerId` = stiker dari `GET /stickers`, teks boleh kosong bila ada stiker; `replyTo` = id pesan yang dibalas, opsional)', params, body: { type: 'object', additionalProperties: false, properties: { body: { type: 'string', maxLength: 500, default: '' }, stickerId: { type: 'integer', minimum: 1, nullable: true }, replyTo: { type: 'integer', minimum: 1, nullable: true } } } }, config: { rateLimit: { max: 30, timeWindow: '1 minute' } } },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'no-store')
      const b = req.body as { body?: string; stickerId?: number | null; replyTo?: number | null }
      return { data: await friends.send(me.id, Number((req.params as { id: number }).id), b.body ?? '', b.stickerId, b.replyTo) }
    }
  )
}
