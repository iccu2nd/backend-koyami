import type { FastifyPluginAsync } from 'fastify'
import type { Redis } from 'ioredis'
import type { Store } from '../core/types.js'
import type { StorageGuard } from '../services/storage/policy.js'
import { createHash } from 'node:crypto'
import type { StickerService } from '../services/stickers.js'
import { UnauthorizedError } from '../core/errors.js'
import type { AuthService } from '../services/auth.js'
import type { StorageManager } from '../services/storage/manager.js'
import { tokenMatches } from './campaigns.js'

// ===== system =====
export const systemRoutes: FastifyPluginAsync<{ store: Store; redis: Redis | null; storage?: StorageGuard }> = async (app, { store, redis, storage }) => {
  app.get(
    '/health',
    {
      schema: { tags: ['system'], summary: 'Health check (PostgreSQL & Redis)' },
      config: { rateLimit: false }
    },
    async () => {
      const [db, cache] = await Promise.all([
        store.ping(),
        redis ? redis.ping().then(() => true, () => false) : Promise.resolve(false)
      ])
      const level = storage ? (await storage.policy().catch(() => undefined))?.level ?? 'ok' : 'ok'
      return { status: db && cache && level !== 'critical' ? 'ok' : 'degraded', db, cache, storage: level }
    }
  )
}

// ===== stickers =====
export const stickerRoutes: FastifyPluginAsync<{ stickers: StickerService }> = async (app, { stickers }) => {
  app.get(
    '/stickers',
    { schema: { tags: ['comments'], summary: 'Daftar stiker komentar (terbaru dulu): `[{ id, url }]`' }, config: { rateLimit: { max: 90, timeWindow: '1 minute' } } },
    async (req, reply) => {
      const items = await stickers.list()
      const etag = `W/"${createHash('sha1').update(items.map(i => i.id).join(',')).digest('base64url').slice(0, 16)}"`
      void reply.header('etag', etag).header('cache-control', 'public, max-age=30, stale-while-revalidate=300')
      if (req.headers['if-none-match'] === etag) return reply.code(304).send()
      return { data: items }
    }
  )
}

// ===== storage =====
const strict = { rateLimit: { max: 30, timeWindow: '1 minute' } }
const heavy = { rateLimit: { max: 5, timeWindow: '1 minute' } }

export const storageRoutes: FastifyPluginAsync<{
  auth: AuthService
  storage: StorageManager
  adminToken?: string
  cronSecret?: string
}> = async (app, { auth, storage, adminToken = '', cronSecret = '' }) => {
  const guard = async (req: { headers: { authorization?: string; 'x-admin-token'?: unknown } }) => {
    if (adminToken && tokenMatches(req.headers['x-admin-token'], adminToken)) return
    await auth.requireOwner(req.headers.authorization)
  }

  app.get('/admin/storage', { onRequest: guard, config: strict, schema: { hide: true } }, async () => ({ data: await storage.status() }))

  app.get<{ Querystring: { limit?: number; kind?: string } }>(
    '/admin/storage/events',
    {
      onRequest: guard,
      config: strict,
      schema: {
        hide: true,
        querystring: {
          type: 'object',
          properties: { limit: { type: 'integer', minimum: 1, maximum: 200, default: 50 }, kind: { type: 'string', maxLength: 20 } }
        }
      }
    },
    async req => ({ data: await storage.events(req.query.limit ?? 50, req.query.kind) })
  )

  app.post<{ Body: { mode?: 'auto' | 'aggressive' | 'compact' } | undefined }>(
    '/admin/storage/maintain',
    {
      onRequest: guard,
      config: heavy,
      schema: { hide: true, body: { type: ['object', 'null'], additionalProperties: false, properties: { mode: { type: 'string', enum: ['auto', 'aggressive', 'compact'] } } } }
    },
    async req => ({ data: await storage.maintain(req.body?.mode ?? 'auto') })
  )

  app.post('/admin/storage/backups', { onRequest: guard, config: heavy, schema: { hide: true } }, async (_req, reply) =>
    reply.code(201).send({ data: await storage.backup() })
  )

  app.get('/admin/storage/export', { onRequest: guard, config: heavy, schema: { hide: true } }, async (_req, reply) => {
    const stamp = new Date().toISOString().replace(/[-:]/g, '').replace(/\..+/, '').replace('T', '-')
    return reply
      .header('content-type', 'application/gzip')
      .header('content-disposition', `attachment; filename="koyami-${stamp}.ndjson.gz"`)
      .header('cache-control', 'no-store')
      .send(await storage.exportStream())
  })

  app.get('/internal/storage/cron', { config: heavy, schema: { hide: true } }, async req => {
    const bearer = /^Bearer (.+)$/.exec(req.headers.authorization ?? '')?.[1]
    if (!cronSecret || !tokenMatches(bearer, cronSecret)) throw new UnauthorizedError('Cron secret tidak valid')
    return { data: await storage.maintain('auto') }
  })
}
