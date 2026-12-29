import type { FastifyPluginAsync, FastifyReply, FastifyRequest } from 'fastify'
import { NotFoundError } from '../core/errors.js'
import type { AuthService } from '../services/auth.js'
import type { AdultService } from '../adult/service.js'
import { imageHeaders } from '../adult/kanzenin.js'

const slug = { type: 'string', minLength: 1, maxLength: 200, pattern: '^[a-z0-9][a-z0-9.-]*$' }
const page = { type: 'integer', minimum: 1, maximum: 500, default: 1 }
const limit = { rateLimit: { max: 60, timeWindow: '1 minute' } }
const hide = { hide: true }
const quiet = 'silent' as const

export const adultRoutes: FastifyPluginAsync<{ auth: AuthService; adult: AdultService }> = async (app, { auth, adult }) => {
  app.addHook('onRequest', async (_req, reply) => void reply.header('cache-control', 'private, no-store'))

  app.get('/premium/adult', { schema: hide, config: limit, logLevel: quiet }, async req => {
    const user = await auth.me(req.headers.authorization)
    return { data: { ...(await adult.settings(user.id)), imageHeaders: imageHeaders() } }
  })

  app.put<{ Body: { show: boolean; confirmAdult?: boolean } }>(
    '/premium/adult',
    {
      schema: { ...hide, body: { type: 'object', required: ['show'], properties: { show: { type: 'boolean' }, confirmAdult: { type: 'boolean' } } } },
      config: limit,
      logLevel: quiet
    },
    async req => {
      const user = await auth.me(req.headers.authorization)
      return { data: { ...(await adult.setShow(user.id, req.body.show, req.body.confirmAdult === true)), imageHeaders: imageHeaders() } }
    }
  )

  // Tanpa login / gratis / toggle mati diperlakukan seperti route yang tidak ada.
  const gate = async (req: FastifyRequest, _reply: FastifyReply) => {
    const user = await auth.me(req.headers.authorization).catch(() => null)
    if (!user) throw new NotFoundError('Route not found')
    await adult.assertAccess(user.id)
  }

  app.get<{ Querystring: { page: number; q?: string } }>(
    '/adult/series',
    { schema: { ...hide, querystring: { type: 'object', properties: { page, q: { type: 'string', maxLength: 80 } } } }, config: limit, logLevel: quiet, preValidation: gate },
    async req => ({ data: await adult.list(req.query.page, req.query.q?.trim() || undefined) })
  )

  app.get<{ Params: { slug: string } }>(
    '/adult/series/:slug',
    { schema: { ...hide, params: { type: 'object', properties: { slug } } }, config: limit, logLevel: quiet, preValidation: gate },
    async req => ({ data: await adult.detail(req.params.slug) })
  )

  app.get<{ Params: { slug: string; chapter: string } }>(
    '/adult/series/:slug/chapters/:chapter',
    { schema: { ...hide, params: { type: 'object', properties: { slug, chapter: slug } } }, config: limit, logLevel: quiet, preValidation: gate },
    async req => ({ data: await adult.chapter(req.params.slug, req.params.chapter) })
  )
}
