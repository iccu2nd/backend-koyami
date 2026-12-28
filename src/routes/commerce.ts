import type { FastifyPluginAsync } from 'fastify'
import type { AuthService } from '../services/auth.js'
import type { ShopService } from '../services/shop.js'
import { NotFoundError } from '../core/errors.js'
import type { CoinService } from '../services/coins.js'
import type { PremiumService, StylePatch } from '../services/premium.js'
import type { NewCode, RedeemService } from '../services/redeem.js'

// ===== shop =====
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

// ===== adminShop =====
export const adminShopRoutes: FastifyPluginAsync<{ auth: AuthService; coins: CoinService; shop: ShopService }> = async (app, { auth, coins, shop }) => {
  const guard = async (req: { headers: { authorization?: string } }) => {
    await auth.requireOwner(req.headers.authorization)
  }
  const strict = { rateLimit: { max: 60, timeWindow: '1 minute' } }
  const idParams = { type: 'object', properties: { id: { type: 'integer', minimum: 1 } }, required: ['id'] }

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

  app.patch<{ Params: { id: number }; Body: { balance?: number; delta?: number; note?: string } }>(
    '/admin/users/:id/diamonds',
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
    async req => ({ data: { balance: await coins.adjustDiamonds(req.params.id, req.body, req.body.note) } })
  )

  app.get('/admin/shop/items', { onRequest: guard, config: strict, schema: { hide: true } }, async () => ({ data: await shop.adminList() }))

  app.put<{ Params: { id: string }; Body: { kind: string; name: string; description?: string; price: number; payload: Record<string, unknown>; active?: boolean; sort?: number; currency?: string } }>(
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
            kind: { type: 'string', enum: ['premium', 'frame', 'theme', 'card', 'shield', 'ticket'] },
            name: { type: 'string', maxLength: 60 },
            description: { type: 'string', maxLength: 200 },
            price: { type: 'integer', minimum: 1, maximum: 1_000_000_000 },
            payload: { type: 'object' },
            active: { type: 'boolean' },
            sort: { type: 'integer', minimum: -1000, maximum: 100000 },
            currency: { type: 'string', enum: ['coins', 'diamonds'] }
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

// ===== coins =====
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
    '/missions',
    { schema: { tags: ['shop'], summary: 'Misi harian dan progresnya' }, config: { rateLimit: { max: 60, timeWindow: '1 minute' } } },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'private, no-store')
      return { data: await coins.missions(me.id) }
    }
  )

  app.post(
    '/missions/:id/claim',
    {
      schema: { tags: ['shop'], summary: 'Klaim hadiah misi', params: { type: 'object', required: ['id'], properties: { id: { type: 'string', maxLength: 20 } } } },
      config: { rateLimit: { max: 30, timeWindow: '1 minute' } }
    },
    async req => {
      const me = await auth.me(req.headers.authorization)
      return { data: await coins.claimMission(me.id, (req.params as { id: string }).id) }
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

// ===== premium =====
const noStore = { 'cache-control': 'no-store' }

export const premiumRoutes: FastifyPluginAsync<{ auth: AuthService; premium: PremiumService }> = async (app, { auth, premium }) => {
  app.patch(
    '/auth/me/style',
    {
      schema: {
        tags: ['premium'],
        summary: 'Tema dan frame avatar ("" = bawaan). Mengubah ke nilai baru khusus Koyami Plus.',
        body: {
          type: 'object',
          properties: { theme: { type: ['string', 'null'], maxLength: 20 }, frame: { type: ['string', 'null'], maxLength: 20 }, card: { type: ['string', 'null'], maxLength: 20 } }
        }
      },
      config: { rateLimit: { max: 30, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      await premium.setStyle(me.id, me.premium, (req.body ?? {}) as StylePatch)
      void reply.headers(noStore)
      return { data: await auth.me(req.headers.authorization) }
    }
  )
}

// ===== redeem =====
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
