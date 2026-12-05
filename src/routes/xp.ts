import type { FastifyPluginAsync } from 'fastify'
import type { AuthService } from '../services/auth.js'
import type { CoinService } from '../services/coins.js'
import type { XpService } from '../services/xp.js'

export const xpRoutes: FastifyPluginAsync<{ auth: AuthService; xp: XpService; coins?: CoinService }> = async (app, { auth, xp, coins }) => {
  app.post(
    '/xp/event',
    {
      schema: {
        tags: ['auth'],
        summary: 'Laporkan aktivitas untuk XP (read = chapter, bookmark = seri, daily = buka app)',
        description: 'Tiap chapter/seri hanya dihitung sekali dan ada batas harian per jenis. Komentar & like dihitung server sendiri. Respons memuat `streak` membaca terbaru; `read` menaikkan streak hari ini walau XP-nya 0. `coinsGained` = Coins yang masuk dari laporan ini (buka harian, baca pertama hari itu, tonggak streak); `user.coins` = saldo terbaru.',
        body: { type: 'object', required: ['type'], properties: { type: { type: 'string', maxLength: 20 }, ref: { type: ['string', 'null'], maxLength: 330 } } }
      },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      const b = req.body as { type: string; ref?: string | null }
      const gained = await xp.report(me.id, b.type, b.ref)
      void reply.header('cache-control', 'no-store')
      const streak = await xp.streak(me.id)
      // Bonus tonggak streak (7/14/30/... hari): hanya dicek saat app melaporkan baca chapter
      if (b.type === 'read') await coins?.streakBonus(me.id, streak.current, streak.readToday).catch(() => 0)
      // Dihitung dari selisih saldo: mencakup Coins harian, baca pertama hari ini, dan bonus streak sekaligus
      const user = gained || (coins && b.type === 'read') ? await auth.me(req.headers.authorization) : me
      return { data: { gained, coinsGained: Math.max(0, user.coins - me.coins), user, streak } }
    }
  )

  app.get(
    '/xp/streak',
    {
      schema: {
        tags: ['auth'],
        summary: 'Streak membaca (hari berturut-turut membaca minimal satu chapter, hari WIB)',
        description: '`current` tetap dihitung bila kemarin membaca dan hari ini belum (`readToday` = false); putus bila kemarin pun tidak membaca.'
      },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'private, no-store')
      return { data: await xp.streak(me.id) }
    }
  )

  app.get(
    '/xp/leaderboard',
    {
      schema: {
        tags: ['auth'],
        summary: 'Papan peringkat: XP season 60 hari (default) atau level / total XP sepanjang waktu (`scope=all`)',
        description:
          'Diurutkan dari XP terbanyak yang dikumpulkan pada season berjalan (`season` = nomornya, 60 hari per season). Bila request membawa token login, `me` berisi posisi peminta (juga bila di luar `limit`). `resetAt` = kapan papan di-reset. Tiap entri memuat `level` dan `xp` (total). `scope=all` mengurutkan berdasarkan total XP (level) sepanjang waktu, tanpa reset (`resetAt` = 0).',
        querystring: {
          type: 'object',
          properties: { limit: { type: 'integer', minimum: 1, maximum: 100, default: 50 }, scope: { type: 'string', enum: ['season', 'all'], default: 'season' } }
        }
      },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization).catch(() => null) // login opsional
      const { limit = 50, scope = 'season' } = req.query as { limit?: number; scope?: 'season' | 'all' }
      void reply.header('cache-control', 'private, no-store')
      return { data: await xp.leaderboard(me ? me.id : null, limit, Date.now(), scope) }
    }
  )
}
