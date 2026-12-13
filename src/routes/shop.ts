import type { FastifyPluginAsync } from 'fastify'
import type { AuthService } from '../services/auth.js'
import type { ShopService } from '../services/shop.js'

export const shopRoutes: FastifyPluginAsync<{ auth: AuthService; shop: ShopService }> = async (app, { auth, shop }) => {
  app.get(
    '/shop',
    {
      schema: {
        tags: ['shop'],
        summary: 'Katalog Shop (harga dalam Coins)',
        description: 'Tanpa login: hanya katalog (`coins` = null). Dengan login: `coins` = saldo dan tiap item memuat `owned` (frame/tema yang sudah dimiliki). Jenis item: `premium` (payload `days`), `frame` & `theme` (payload `id`).'
      },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      void reply.header('cache-control', 'private, no-store')
      return { data: await shop.list(auth.viewerId(req.headers.authorization)) }
    }
  )

  app.post(
    '/shop/buy',
    {
      schema: {
        tags: ['shop'],
        summary: 'Beli item dengan Coins',
        description:
          'Harga ditetapkan server. Saldo tidak cukup → `402 INSUFFICIENT_COINS`; frame/tema yang sudah dimiliki → `409`; item tidak ada/nonaktif → `404`. ' +
          'Kirim `requestId` unik per tap (8–64 karakter) supaya retry/tap ganda tidak menagih dua kali (balasan `duplicate: true`). Respons memuat `user` terbaru (saldo, Koyami Plus, frame/tema).',
        body: {
          type: 'object',
          required: ['itemId'],
          additionalProperties: false,
          properties: { itemId: { type: 'string', maxLength: 40 }, requestId: { type: 'string', maxLength: 64 } }
        }
      },
      config: { rateLimit: { max: 20, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      const b = req.body as { itemId: string; requestId?: string }
      const result = await shop.buy(me.id, b.itemId, b.requestId)
      void reply.header('cache-control', 'no-store')
      return { data: { ...result, user: await auth.me(req.headers.authorization) } }
    }
  )

  app.get(
    '/shop/purchases',
    {
      schema: { tags: ['shop'], summary: 'Riwayat pembelian', querystring: { type: 'object', properties: { limit: { type: 'integer', minimum: 1, maximum: 100, default: 30 } } } },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'private, no-store')
      return { data: await shop.purchases(me.id, (req.query as { limit?: number }).limit ?? 30) }
    }
  )
}
