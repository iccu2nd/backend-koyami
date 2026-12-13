import type { FastifyPluginAsync } from 'fastify'
import { GIVEAWAY_MAX_TOTAL, GIVEAWAY_MAX_WINNERS, GIVEAWAY_MODES } from '../core/giveaway.js'
import { AppError } from '../core/errors.js'
import type { AuthService } from '../services/auth.js'
import type { ChatService } from '../services/chat.js'
import type { GiveawayService } from '../services/giveaways.js'
import { assertNotMuted } from './comments.js'

const limit = (max: number) => ({ rateLimit: { max, timeWindow: '1 minute' } })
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
