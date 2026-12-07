import type { FastifyPluginAsync } from 'fastify'
import type { AuthService } from '../services/auth.js'
import type { CoinService } from '../services/coins.js'

export const coinRoutes: FastifyPluginAsync<{ auth: AuthService; coins: CoinService }> = async (app, { auth, coins }) => {
  app.get(
    '/coins',
    {
      schema: {
        tags: ['shop'],
        summary: 'Saldo Coins',
        description: 'Coins didapat dari buka app harian, membaca (hari baca pertama + bonus streak), juara season Top 3, owner (panel admin), dan giveaway pengguna lain. Dipakai sebagai alat bayar di Shop (`/shop`).'
      },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'private, no-store')
      return { data: { balance: me.coins } }
    }
  )

  app.get(
    '/coins/history',
    {
      schema: {
        tags: ['shop'],
        summary: 'Riwayat Coins (terbaru dulu)',
        description: '`next` = isi ke `before` untuk halaman berikutnya (null = habis). `delta` + masuk / − keluar, `balance` = saldo sesudahnya.',
        querystring: { type: 'object', properties: { limit: { type: 'integer', minimum: 1, maximum: 100, default: 30 }, before: { type: 'integer', minimum: 1 } } }
      },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      const { limit = 30, before } = req.query as { limit?: number; before?: number }
      void reply.header('cache-control', 'private, no-store')
      return { data: await coins.history(me.id, limit, before) }
    }
  )
}
