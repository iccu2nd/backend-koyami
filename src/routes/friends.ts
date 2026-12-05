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
    { schema: { tags: ['friends'], summary: 'Kirim pesan ke teman (1–500 karakter; `stickerId` = stiker dari `GET /stickers`, teks boleh kosong bila ada stiker)', params, body: { type: 'object', additionalProperties: false, properties: { body: { type: 'string', maxLength: 500, default: '' }, stickerId: { type: 'integer', minimum: 1, nullable: true } } } }, config: { rateLimit: { max: 30, timeWindow: '1 minute' } } },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'no-store')
      return { data: await friends.send(me.id, Number((req.params as { id: number }).id), (req.body as { body?: string; stickerId?: number | null }).body ?? '', (req.body as { stickerId?: number | null }).stickerId) }
    }
  )
}
