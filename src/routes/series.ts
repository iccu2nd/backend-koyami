import type { FastifyPluginAsync } from 'fastify'
import type { AuthService } from '../services/auth.js'
import type { ScraperService } from '../services/scraper.js'
import { isAdultProvider } from '../core/types.js'
import { requireAdult } from './adult.js'
import { R, idParam } from './schemas.js'

const publicCache = (seconds: number, edge = seconds) => ({
  'cache-control': `public, max-age=${seconds}, s-maxage=${edge}, stale-while-revalidate=${Math.max(edge * 10, 600)}`
})

const NO_STORE = { 'cache-control': 'no-store' }
const wantsRefresh = (q: unknown) => (q as { refresh?: string } | undefined)?.refresh === '1'

export const seriesRoutes: FastifyPluginAsync<{ svc: ScraperService; auth: AuthService; adultSvc: ScraperService }> = async (app, { svc, auth, adultSvc }) => {
  const adultId = (id: string) => isAdultProvider(id.split(':')[0])
  const seriesId = idParam('Id seri unified, mis. "shinigami:<uuid>", "lumos:<slug>", "kiryuu:<slug>"')

  app.get<{ Params: { id: string } }>(
    '/series/:id',
    {
      schema: {
        tags: ['series'],
        summary: 'Detail seri + daftar chapter',
        description: 'Jika provider asal gagal, otomatis dialihkan ke provider lain yang memiliki judul sama (`meta.fallback = true`).',
        params: seriesId,
        response: R.detail
      }
    },
    async (req, reply) => {
      const refresh = wantsRefresh(req.query)
      if (adultId(req.params.id)) {
        await requireAdult(auth, req) // 18+: tidak pernah di-cache publik
        return reply.headers({ 'cache-control': 'private, no-store' }).send(await adultSvc.detail(req.params.id, refresh))
      }
      return reply.headers(refresh ? NO_STORE : publicCache(300, 60)).send(await svc.detail(req.params.id, refresh))
    }
  )

  app.get<{ Params: { id: string } }>(
    '/chapters/:id',
    {
      schema: {
        tags: ['chapters'],
        summary: 'Gambar chapter',
        description:
          'Id chapter diambil dari `chapters[].id`. Jika provider gagal, dicarikan chapter bernomor sama di provider lain. ' +
          'Unduh gambar dengan header `imageHeaders`.',
        params: idParam('Id chapter unified, mis. "shinigami:<uuid>", "lumos:<slug>:<chapter-slug>", "kiryuu:<slug>:<chapter-slug>"'),
        response: R.chapter
      }
    },
    async (req, reply) => {
      const refresh = wantsRefresh(req.query)
      if (adultId(req.params.id)) {
        await requireAdult(auth, req)
        return reply.headers({ 'cache-control': 'private, no-store' }).send(await adultSvc.chapter(req.params.id, refresh))
      }
      return reply.headers(refresh ? NO_STORE : publicCache(900, 3600)).send(await svc.chapter(req.params.id, refresh))
    }
  )

  app.post<{ Params: { id: string }; Body: { seriesId: string } }>(
    '/chapters/:id/broken',
    {
      schema: {
        tags: ['chapters'],
        summary: 'Laporkan chapter tanpa gambar / gagal dimuat — wajib login',
        params: idParam('Id chapter unified'),
        body: { type: 'object', required: ['seriesId'], properties: { seriesId: { type: 'string', maxLength: 330 } } }
      },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      await auth.me(req.headers.authorization)
      await svc.markBroken(req.params.id, req.body.seriesId)
      void reply.header('cache-control', 'no-store')
      return { data: { ok: true } }
    }
  )
}
