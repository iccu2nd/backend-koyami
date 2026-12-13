import type { FastifyPluginAsync } from 'fastify'
import { NotFoundError } from '../core/errors.js'
import type { AuthService } from '../services/auth.js'
import type { NewCode, RedeemService } from '../services/redeem.js'

const limit = (max: number) => ({ rateLimit: { max, timeWindow: '1 minute' } })
const params = { type: 'object', required: ['id'], properties: { id: { type: 'integer', minimum: 1 } } }
const int = (minimum: number, maximum: number) => ({ type: 'integer', minimum, maximum })

export const redeemRoutes: FastifyPluginAsync<{ auth: AuthService; redeem: RedeemService }> = async (app, { auth, redeem }) => {
  const owner = async (req: { headers: { authorization?: string } }) => { await auth.requireOwner(req.headers.authorization) }

  app.post<{ Body: { code: string } }>('/redeem', {
    config: limit(8), // membatasi tebak-tebakan kode
    schema: { tags: ['redeem'], body: { type: 'object', required: ['code'], additionalProperties: false, properties: { code: { type: 'string', minLength: 1, maxLength: 40 } } } }
  }, async req => {
    const me = await auth.me(req.headers.authorization)
    return { data: await redeem.redeem(me.id, req.body.code) }
  })

  app.get('/admin/redeem', { onRequest: owner, config: limit(30), schema: { hide: true } }, async () => ({ data: await redeem.list() }))

  app.post<{ Body: NewCode }>('/admin/redeem', {
    onRequest: owner,
    config: limit(20),
    schema: {
      hide: true,
      body: {
        type: 'object',
        required: ['rewardType', 'rewardAmount', 'maxUses', 'days'],
        additionalProperties: false,
        properties: {
          code: { type: 'string', maxLength: 32 },
          rewardType: { type: 'string', enum: ['premium', 'coins'] },
          rewardAmount: int(1, 1_000_000),
          maxUses: int(1, 100_000),
          days: int(1, 365)
        }
      }
    }
  }, async (req, reply) => reply.code(201).send({ data: await redeem.create(req.body) }))

  app.get<{ Params: { id: number } }>('/admin/redeem/:id/uses', { onRequest: owner, config: limit(30), schema: { hide: true, params } }, async req => ({ data: await redeem.uses(req.params.id) }))

  app.delete<{ Params: { id: number } }>('/admin/redeem/:id', { onRequest: owner, config: limit(20), schema: { hide: true, params } }, async req => {
    if (!(await redeem.remove(req.params.id))) throw new NotFoundError('Kode tidak ditemukan')
    return { data: { deleted: true } }
  })
}
