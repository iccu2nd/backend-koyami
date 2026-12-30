import type { FastifyPluginAsync } from 'fastify'
import type { AuthService } from '../services/auth.js'
import type { ChatService } from '../services/chat.js'
import type { GiveawayService } from '../services/giveaways.js'
import { assertNotMuted } from './comments.js'
import type { FriendService } from '../services/friends.js'
import type { NotificationService, ReadKind } from '../services/notifications.js'
import type { Hub } from '../services/hub.js'

// ===== chat =====
const limit = (max: number) => ({ rateLimit: { max, timeWindow: '1 minute' } })

export const chatRoutes: FastifyPluginAsync<{ auth: AuthService; chat: ChatService; giveaways: GiveawayService }> = async (app, { auth, chat, giveaways }) => {
  app.get(
    '/chat',
    {
      schema: { tags: ['chat'], summary: 'Global Chat: 200 pesan terakhir (lama → baru). Publik — tamu boleh membaca.' },
      config: limit(240)
    },
    async (req, reply) => {
      void reply.header('cache-control', 'no-store')
      void giveaways.sweepSoon().catch(() => {})
      const me = req.headers.authorization ? await auth.me(req.headers.authorization).catch(() => null) : null
      return { data: await chat.listFor(me?.id ?? null) }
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

  app.get(
    '/chat/:id/reaction',
    { schema: { tags: ['chat'], summary: 'Daftar orang yang bereaksi pada pesan. Publik.', params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } } }, config: limit(120) },
    async (req, reply) => {
      void reply.header('cache-control', 'no-store')
      return { data: await chat.reactors((req.params as { id: number }).id) }
    }
  )

  app.put(
    '/chat/:id/reaction',
    { schema: { tags: ['chat'], summary: 'Reaksi emoji pada pesan (`emoji` kosong = cabut) — wajib login', params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } }, body: { type: 'object', required: ['emoji'], properties: { emoji: { type: 'string', maxLength: 16 } } } }, config: limit(60) },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      assertNotMuted(user)
      void reply.header('cache-control', 'no-store')
      return { data: await chat.react(user.id, (req.params as { id: number }).id, (req.body as { emoji: string }).emoji) }
    }
  )

  app.post(
    '/chat/:id/report',
    { schema: { tags: ['chat'], summary: 'Laporkan pesan orang lain — wajib login', params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } } }, config: limit(20) },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      await chat.report(user.id, (req.params as { id: number }).id, (req.body as { reason?: string } | undefined)?.reason)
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

// ===== friends =====
export const friendRoutes: FastifyPluginAsync<{ auth: AuthService; friends: FriendService }> = async (app, { auth, friends }) => {
  const params = { type: 'object', required: ['id'], properties: { id: { type: 'integer', minimum: 1, maximum: 2147483647 } } }

  app.get('/blocks', { schema: { tags: ['friends'], summary: 'ID pengguna yang kamu blokir' }, config: { rateLimit: { max: 60, timeWindow: '1 minute' } } }, async (req, reply) => {
    const me = await auth.me(req.headers.authorization)
    void reply.header('cache-control', 'private, no-store')
    return { data: await friends.blocks(me.id) }
  })
  for (const method of ['POST', 'DELETE'] as const) {
    app.route({
      method, url: '/blocks/:id',
      schema: { tags: ['friends'], summary: method === 'POST' ? 'Blokir pengguna' : 'Buka blokir', params },
      config: { rateLimit: { max: 30, timeWindow: '1 minute' } },
      handler: async (req, reply) => {
        const me = await auth.me(req.headers.authorization)
        const id = Number((req.params as { id: number }).id)
        await (method === 'POST' ? friends.block(me.id, id) : friends.unblock(me.id, id))
        void reply.header('cache-control', 'private, no-store')
        return { data: { ok: true } }
      }
    })
  }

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

  app.put(
    '/friends/:id/messages/:messageId/reaction',
    {
      schema: {
        tags: ['friends'],
        summary: 'Reaksi emoji pada pesan pribadi (`emoji` kosong = cabut) — hanya sesama teman',
        params: { type: 'object', required: ['id', 'messageId'], properties: { id: { type: 'integer', minimum: 1, maximum: 2147483647 }, messageId: { type: 'integer', minimum: 1 } } },
        body: { type: 'object', required: ['emoji'], properties: { emoji: { type: 'string', maxLength: 16 } } }
      },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      const p = req.params as { id: number; messageId: number }
      void reply.header('cache-control', 'private, no-store')
      return { data: await friends.react(me.id, Number(p.id), Number(p.messageId), (req.body as { emoji: string }).emoji) }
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

// ===== notifications =====
export const notificationRoutes: FastifyPluginAsync<{ auth: AuthService; notifications: NotificationService }> = async (app, { auth, notifications }) => {
  app.get(
    '/notifications',
    {
      schema: { tags: ['auth'], summary: 'Notifikasi: balasan & like pada komentarmu (terbaru dulu, maks. 50)' },
      config: limit(60)
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'no-store')
      return { data: await notifications.list(me.id) }
    }
  )

  app.get(
    '/notifications/unread',
    {
      schema: { tags: ['auth'], summary: 'Jumlah belum dibaca: `count` (total, untuk pil merah), `notif` (Aktivitas), `info` (Informasi)' },
      config: limit(120)
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'no-store')
      return { data: await notifications.unreadCount(me.id) }
    }
  )

  app.post(
    '/notifications/read',
    {
      schema: {
        tags: ['auth'],
        summary: 'Tandai notifikasi / pengumuman sudah dibaca',
        description: '`kind=notif` (tab Aktivitas), `kind=info` (tab Informasi) atau `all` (default).',
        querystring: { type: 'object', properties: { kind: { type: 'string', enum: ['all', 'notif', 'info'], default: 'all' } } }
      },
      config: limit(60)
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      await notifications.markRead(me.id, ((req.query as { kind?: ReadKind }).kind ?? 'all'))
      void reply.header('cache-control', 'no-store')
      return { data: { ok: true } }
    }
  )
}

// ===== ws =====
export const wsRoutes: FastifyPluginAsync<{ auth: AuthService; hub: Hub; friends: FriendService }> = async (app, { auth, hub, friends }) => {
  app.get('/ws', { websocket: true, schema: { hide: true } }, async (socket, req) => {
    const token = (req.query as { token?: string }).token
    let id: number | null = null
    if (token) {
      try {
        id = (await auth.me(`Bearer ${token}`)).id
      } catch {
        socket.close(4401, 'unauthorized')
        return
      }
    }
    hub.add(id, socket)
    if (id != null) {
      socket.on('message', (raw: Buffer | ArrayBuffer | Buffer[]) => {
        const text = Array.isArray(raw) ? Buffer.concat(raw).toString() : Buffer.from(raw as ArrayBuffer).toString()
        if (text.length > 200) return
        try {
          const m = JSON.parse(text) as { t?: string; peer?: unknown; upTo?: unknown }
          if (m.t === 'read') void friends.markRead(id as number, Number(m.peer), Number(m.upTo))
        } catch {
        }
      })
    }
    // Detak jantung: koneksi yang tidak membalas ping (sinyal putus) diputus, supaya tidak nyangkut "Online".
    let alive = true
    socket.on('pong', () => { alive = true })
    const timer = setInterval(() => {
      if (!alive) return socket.terminate()
      alive = false
      socket.ping()
    }, 15_000)
    socket.on('close', () => clearInterval(timer))
    socket.on('error', () => socket.close())
  })
}
