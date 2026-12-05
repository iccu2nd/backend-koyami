import type { FastifyPluginAsync } from 'fastify'
import { NotFoundError } from '../core/errors.js'
import type { AuthService } from '../services/auth.js'
import type { CoinService } from '../services/coins.js'
import type { ShopService } from '../services/shop.js'

/** Panel owner untuk Coins & Shop (tidak tampil di /docs). */
export const adminShopRoutes: FastifyPluginAsync<{ auth: AuthService; coins: CoinService; shop: ShopService }> = async (app, { auth, coins, shop }) => {
  const guard = async (req: { headers: { authorization?: string } }) => {
    await auth.requireOwner(req.headers.authorization)
  }
  const strict = { rateLimit: { max: 60, timeWindow: '1 minute' } }
  const idParams = { type: 'object', properties: { id: { type: 'integer', minimum: 1 } }, required: ['id'] }

  /** Atur saldo Coins user: kirim tepat satu dari `balance` (nilai total) atau `delta` (+/−). */
  app.patch<{ Params: { id: number }; Body: { balance?: number; delta?: number; note?: string } }>(
    '/admin/users/:id/coins',
    {
      onRequest: guard,
      config: strict,
      schema: {
        hide: true,
        params: idParams,
        body: {
          type: 'object',
          additionalProperties: false,
          properties: {
            balance: { type: 'integer', minimum: 0, maximum: 1_000_000_000_000 },
            delta: { type: 'integer', minimum: -1_000_000_000_000, maximum: 1_000_000_000_000 },
            note: { type: 'string', maxLength: 200 }
          }
        }
      }
    },
    async req => ({ data: { balance: await coins.adminAdjust(req.params.id, req.body, req.body.note) } })
  )

  app.get<{ Params: { id: number }; Querystring: { limit?: number; before?: number } }>(
    '/admin/users/:id/coins',
    { onRequest: guard, config: strict, schema: { hide: true, params: idParams, querystring: { type: 'object', properties: { limit: { type: 'integer', minimum: 1, maximum: 100 }, before: { type: 'integer', minimum: 1 } } } } },
    async req => ({ data: { balance: await coins.balance(req.params.id), ...(await coins.history(req.params.id, req.query.limit ?? 30, req.query.before)) } })
  )

  app.get('/admin/shop/items', { onRequest: guard, config: strict, schema: { hide: true } }, async () => ({ data: await shop.adminList() }))

  app.put<{ Params: { id: string }; Body: { kind: string; name: string; description?: string; price: number; payload: Record<string, unknown>; active?: boolean; sort?: number } }>(
    '/admin/shop/items/:id',
    {
      onRequest: guard,
      config: strict,
      schema: {
        hide: true,
        params: { type: 'object', properties: { id: { type: 'string', maxLength: 40 } }, required: ['id'] },
        body: {
          type: 'object',
          required: ['kind', 'name', 'price', 'payload'],
          additionalProperties: false,
          properties: {
            kind: { type: 'string', enum: ['premium', 'frame', 'theme', 'card'] },
            name: { type: 'string', maxLength: 60 },
            description: { type: 'string', maxLength: 200 },
            price: { type: 'integer', minimum: 1, maximum: 1_000_000_000 },
            payload: { type: 'object' },
            active: { type: 'boolean' },
            sort: { type: 'integer', minimum: -1000, maximum: 100000 }
          }
        }
      }
    },
    async req => ({ data: await shop.adminUpsert(req.params.id, req.body) })
  )

  app.delete<{ Params: { id: string } }>(
    '/admin/shop/items/:id',
    { onRequest: guard, config: strict, schema: { hide: true, params: { type: 'object', properties: { id: { type: 'string', maxLength: 40 } }, required: ['id'] } } },
    async req => {
      if (!(await shop.adminDeactivate(req.params.id))) throw new NotFoundError('Item tidak ditemukan')
      return { data: { ok: true } }
    }
  )
}
