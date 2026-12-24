import { timingSafeEqual } from 'node:crypto'
import type { FastifyPluginAsync } from 'fastify'
import type { AnnouncementRepo } from '../services/announcements.js'
import { envelope } from './schemas.js'
import type { PopupRepo } from '../services/popups.js'
import { UnauthorizedError, NotFoundError, AppError } from '../core/errors.js'
import type { SeasonChampions } from '../services/champions.js'
import type { AuthService } from '../services/auth.js'
import type { EventService, NewEvent } from '../services/events.js'
import { GIVEAWAY_MAX_TOTAL, GIVEAWAY_MAX_WINNERS, GIVEAWAY_MODES } from '../core/giveaway.js'
import type { ChatService } from '../services/chat.js'
import type { GiveawayService } from '../services/giveaways.js'
import { assertNotMuted } from './comments.js'

// ===== announcements =====
const publicCache = (seconds: number) => ({ 'cache-control': `public, max-age=${seconds}` })

export function tokenMatches(given: unknown, expected: string): boolean {
  if (typeof given !== 'string' || !expected) return false
  const a = Buffer.from(given)
  const b = Buffer.from(expected)
  return a.length === b.length && timingSafeEqual(a, b)
}

const item = {
  type: 'object',
  properties: {
    id: { type: 'integer' },
    title: { type: 'string' },
    body: { type: 'string' },
    url: { type: 'string', nullable: true },
    createdAt: { type: 'integer' },
    expiresAt: { type: 'integer', nullable: true }
  }
} as const

export const announcementRoutes: FastifyPluginAsync<{ repo: AnnouncementRepo }> = async (app, { repo }) => {
  app.get(
    '/announcements',
    {
      schema: {
        tags: ['catalog'],
        summary: 'Pengumuman untuk aplikasi',
        description: 'Pengumuman aktif (default 5, maks. 50 lewat `limit`; terbaru dulu). Aplikasi menyembunyikan bagian ini jika kosong.',
        querystring: {
          type: 'object',
          properties: {
            limit: { type: 'integer', minimum: 1, maximum: 50, default: 5 }
          }
        },
        response: { 200: envelope({ type: 'array', items: item }) }
      }
    },
    async (req, reply) => {
      const q = req.query as { limit?: number }
      return reply.headers(publicCache(60)).send({ data: await repo.active(q.limit ?? 5) })
    }
  )
}

// ===== popups =====
const popupItem = {
  type: 'object',
  properties: {
    id: { type: 'integer' },
    title: { type: 'string' },
    body: { type: 'string' },
    imageUrl: { type: 'string', nullable: true },
    buttonText: { type: 'string', nullable: true },
    buttonUrl: { type: 'string', nullable: true },
    repeat: { type: 'boolean' },
    createdAt: { type: 'integer' },
    expiresAt: { type: 'integer', nullable: true }
  }
} as const

export const popupRoutes: FastifyPluginAsync<{ repo: PopupRepo }> = async (app, { repo }) => {
  app.get(
    '/popups',
    {
      schema: {
        tags: ['catalog'],
        summary: 'Popup saat aplikasi dibuka',
        description: 'Popup aktif (terbaru dulu, maks. 5). Aplikasi menampilkannya satu per satu dan mengingat yang sudah ditutup.',
        response: { 200: envelope({ type: 'array', items: popupItem }) }
      }
    },
    async (_req, reply) => reply.headers({ 'cache-control': 'public, max-age=30' }).send({ data: await repo.active(5) })
  )
}

// ===== champions =====
const limit = (max: number) => ({ rateLimit: { max, timeWindow: '1 minute' } })

export const championRoutes: FastifyPluginAsync<{ champions: SeasonChampions; cronSecret?: string }> = async (app, { champions, cronSecret = '' }) => {
  app.get<{ Params: { id: number } }>(
    '/users/:id/champions',
    {
      schema: { tags: ['xp'], summary: 'Riwayat juara papan XP season', params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } } },
      config: limit(120)
    },
    async (req, reply) => {
      reply.headers({ 'cache-control': 'public, max-age=60' })
      return { data: await champions.history(req.params.id) }
    }
  )

  app.get('/internal/champions/cron', { config: limit(5), schema: { hide: true } }, async req => {
    const bearer = /^Bearer (.+)$/.exec(req.headers.authorization ?? '')?.[1]
    if (!cronSecret || !tokenMatches(bearer, cronSecret)) throw new UnauthorizedError('Cron secret tidak valid')
    return { data: await champions.finalize() }
  })
}

// ===== events =====
const params = { type: 'object', required: ['id'], properties: { id: { type: 'integer', minimum: 1 } } }
const int = (minimum: number, maximum: number) => ({ type: 'integer', minimum, maximum })

export const eventRoutes: FastifyPluginAsync<{ auth: AuthService; events: EventService }> = async (app, { auth, events }) => {
  const owner = async (req: { headers: { authorization?: string } }) => { await auth.requireOwner(req.headers.authorization) }

  app.get('/events', { config: limit(60), schema: { tags: ['events'] } }, async (req, reply) => {
    const h = req.headers.authorization
    const me = h ? await auth.me(h).catch(() => null) : null
    void reply.header('cache-control', 'private, no-store')
    return { data: await events.list(me?.id ?? null) }
  })

  app.post<{ Params: { id: number } }>('/events/:id/claim', { config: limit(20), schema: { tags: ['events'], params } }, async req => {
    const me = await auth.me(req.headers.authorization)
    return { data: await events.claim(me.id, req.params.id) }
  })

  app.post<{ Body: NewEvent }>('/admin/events', {
    onRequest: owner,
    config: limit(20),
    schema: {
      hide: true,
      body: {
        type: 'object',
        required: ['title', 'target', 'days', 'rewardType', 'rewardAmount'],
        additionalProperties: false,
        properties: {
          title: { type: 'string', minLength: 1, maxLength: 80 },
          description: { type: 'string', maxLength: 300 },
          target: int(1, 10_000),
          days: int(1, 90),
          streakDays: int(0, 90),
          rewardType: { type: 'string', enum: ['premium', 'coins'] },
          rewardAmount: int(1, 1_000_000),
          maxWinners: int(0, 10_000)
        }
      }
    }
  }, async (req, reply) => reply.code(201).send({ data: await events.create(req.body) }))

  app.delete<{ Params: { id: number } }>('/admin/events/:id', { onRequest: owner, config: limit(20), schema: { hide: true, params } }, async req => {
    if (!(await events.remove(req.params.id))) throw new NotFoundError('Event tidak ditemukan')
    return { data: { deleted: true } }
  })
}

// ===== giveaways =====
const idParams = { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } }

export const giveawayRoutes: FastifyPluginAsync<{ auth: AuthService; chat: ChatService; giveaways: GiveawayService }> = async (app, { auth, chat, giveaways }) => {
  app.post(
    '/giveaways',
    {
      schema: {
        tags: ['chat'],
        summary: 'Bagi-bagi Coins di Global Chat (khusus Koyami Plus)',
        description:
          'Coins `total` langsung dipotong dan kartu giveaway tampil di chat. `mode`: `equal` = dibagi rata, `rank` = pengambil pertama dapat paling banyak lalu menurun. Sisa yang tidak diambil dalam 24 jam dikembalikan ke pengirim.',
        body: {
          type: 'object',
          required: ['total', 'winners', 'mode'],
          properties: {
            total: { type: 'integer', minimum: 1, maximum: GIVEAWAY_MAX_TOTAL },
            winners: { type: 'integer', minimum: 1, maximum: GIVEAWAY_MAX_WINNERS },
            mode: { type: 'string', enum: [...GIVEAWAY_MODES] },
            message: { type: 'string', maxLength: 200, default: '' }
          }
        }
      },
      config: limit(10)
    },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      assertNotMuted(user)
      if (!user.premium) throw new AppError(403, 'PREMIUM_REQUIRED', 'Giveaway khusus pengguna Koyami Plus')
      void reply.header('cache-control', 'no-store')
      const b = req.body as { total: number; winners: number; mode: string; message?: string }
      const made = await giveaways.create(user.id, b)
      const message = await chat.one(made.messageId)
      chat.notify()
      return { data: { message, balance: made.balance } }
    }
  )

  app.post(
    '/giveaways/:id/claim',
    { schema: { tags: ['chat'], summary: 'Ambil bagian giveaway — wajib login; satu akun satu kali, pengirim tidak bisa mengambil miliknya', params: idParams }, config: limit(60) },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'no-store')
      const res = await giveaways.claim(user.id, (req.params as { id: number }).id)
      chat.notify()
      return { data: res }
    }
  )

  app.get(
    '/giveaways/:id',
    { schema: { tags: ['chat'], summary: 'Detail giveaway: pengambil beserta jumlahnya dan bagianmu (`mine`)', params: idParams }, config: limit(60) },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'private, no-store')
      return { data: await giveaways.detail((req.params as { id: number }).id, user.id) }
    }
  )
}
