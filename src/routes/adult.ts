import type { FastifyPluginAsync, FastifyRequest } from 'fastify'
import { AppError } from '../core/errors.js'
import type { AuthService } from '../services/auth.js'
import { AuthService as Auth } from '../services/auth.js'
import type { ScraperService } from '../services/scraper.js'
import { Q, R } from './schemas.js'

const PRIVATE = { 'cache-control': 'private, no-store' }

/** Pintu komik dewasa: wajib login, Premium aktif, dan sudah diaktifkan pengguna. Tidak pernah di-cache publik/CDN. */
export const requireAdult = async (auth: AuthService, req: FastifyRequest) => {
  const u = await auth.me(req.headers.authorization)
  if (!u.premium) throw new AppError(403, 'PREMIUM_REQUIRED', 'Komik dewasa khusus pengguna Premium')
  if (!Auth.adultAllowed(u)) throw new AppError(403, 'ADULT_DISABLED', 'Aktifkan komik dewasa di menu Privasi')
  return u
}

interface Paged { page: number; limit: number }

export const adultRoutes: FastifyPluginAsync<{ auth: AuthService; adultSvc: ScraperService }> = async (app, { auth, adultSvc }) => {
  app.get<{ Querystring: Paged }>(
    '/adult/latest',
    { schema: { tags: ['adult'], summary: 'Update terbaru komik dewasa (18+) — Premium + diaktifkan', querystring: Q.latest, response: R.list }, config: { rateLimit: { max: 60, timeWindow: '1 minute' } } },
    async (req, reply) => {
      await requireAdult(auth, req)
      return reply.headers(PRIVATE).send(await adultSvc.latest({ ...req.query, provider: 'manhwadesu' }))
    }
  )

  app.get<{ Querystring: Paged & { q: string } }>(
    '/adult/search',
    { schema: { tags: ['adult'], summary: 'Cari komik dewasa (18+) — Premium + diaktifkan', querystring: Q.search, response: R.list }, config: { rateLimit: { max: 40, timeWindow: '1 minute' } } },
    async (req, reply) => {
      await requireAdult(auth, req)
      return reply.headers(PRIVATE).send(await adultSvc.search(req.query.q.trim(), { ...req.query, provider: 'manhwadesu' }))
    }
  )
}
