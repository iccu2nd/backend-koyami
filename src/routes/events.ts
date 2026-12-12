import type { FastifyPluginAsync } from 'fastify'
import { NotFoundError } from '../core/errors.js'
import type { AuthService } from '../services/auth.js'
import type { EventService, NewEvent } from '../services/events.js'

const limit = (max: number) => ({ rateLimit: { max, timeWindow: '1 minute' } })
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
