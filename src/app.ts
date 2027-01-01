import { createHash } from 'node:crypto'
import compress from '@fastify/compress'
import rateLimit from '@fastify/rate-limit'
import Fastify from 'fastify'
import { Redis } from 'ioredis'
import type { Config } from './config.js'
import { Cache } from './core/cache.js'
import { AppError, dbErrorStatus } from './core/errors.js'
import { applySecurityHeaders } from './core/security.js'
import { parseId } from './core/util.js'
import { createPool, migrate } from './db/pool.js'
import { PgStore } from './db/store.js'
import { createProviders } from './providers/index.js'
import { adminRoutes } from './routes/admin.js'
import { announcementRoutes, popupRoutes, giveawayRoutes, eventRoutes, championRoutes } from './routes/campaigns.js'
import { authRoutes } from './routes/auth.js'
import { catalogRoutes, seriesRoutes } from './routes/browse.js'
import { chatRoutes, friendRoutes, wsRoutes, notificationRoutes } from './routes/social.js'
import { EventService } from './services/events.js'
import { redeemRoutes, coinRoutes, shopRoutes, adminShopRoutes, premiumRoutes } from './routes/commerce.js'
import { downloadRoutes, libraryRoutes, readingRoutes, xpRoutes } from './routes/activity.js'
import { DownloadQuotaService } from './services/downloadQuota.js'
import { RedeemService } from './services/redeem.js'
import { FriendService } from './services/friends.js'
import { Hub } from './services/hub.js'
import { commentRoutes } from './routes/comments.js'
import { stickerRoutes, storageRoutes, systemRoutes } from './routes/misc.js'
import { shareRoutes } from './routes/share.js'
import { StorageManager } from './services/storage/manager.js'
import { AnnouncementRepo } from './services/announcements.js'
import { PopupRepo } from './services/popups.js'
import { AuthService } from './services/auth.js'
import { ChatService } from './services/chat.js'
import { GiveawayService } from './services/giveaways.js'
import { CoinService } from './services/coins.js'
import { ShopService } from './services/shop.js'
import { CommentService } from './services/comments.js'
import { StickerService } from './services/stickers.js'
import { LibraryService } from './services/library.js'
import { syncDevAccounts } from './services/dev.js'
import { NotificationService } from './services/notifications.js'
import { PremiumService } from './services/premium.js'
import { PushService } from './services/push.js'
import { ReadingService } from './services/reading.js'
import { ScraperService } from './services/scraper.js'
import { ViewCounter } from './services/views.js'
import { Warmer } from './services/warmer.js'
import { SeasonChampions } from './services/champions.js'
import { XpService } from './services/xp.js'
import { TelegramBot } from './services/telegram.js'

export async function createApp(cfg: Config, opts: { docs?: boolean } = {}) {
  const docs = opts.docs ?? (process.env.NODE_ENV !== 'production' || process.env.ENABLE_DOCS === '1')
  const app = Fastify({
    logger: {
      level: cfg.logLevel,
      serializers: { req: (req: { method: string; url: string; host?: string; ip?: string }) => ({ method: req.method, url: req.url.replace(/([?&]token=)[^&]*/g, '$1***'), host: req.host, remoteAddress: req.ip }) }
    },
    trustProxy:
      typeof cfg.trustProxy === 'number'
        ? ((_addr: string, hop: number) => hop < (cfg.trustProxy as number))
        : cfg.trustProxy,
    maxParamLength: 300,
    keepAliveTimeout: 65_000,
    connectionTimeout: 30_000
  })
  const log = app.log

  // Username tidak pernah dikirim ke klien: diganti nama tampilan (aplikasi lama tetap terbaca).
  app.setReplySerializer(payload => JSON.stringify(payload, function (this: any, k: string, v: unknown) {
    return k === 'username' && 'displayName' in this ? this.displayName || 'Pengguna' : v
  }))

  const pool = createPool(cfg)
  if (cfg.autoMigrate) {
    const applied = await migrate(pool)
    if (applied.length) log.info({ applied }, 'migrations applied')
  }
  await syncDevAccounts(pool, cfg.auth.devEmails).catch(e => log.warn({ err: (e as Error).message }, 'dev accounts sync failed'))
  const storage = new StorageManager(pool, log, cfg.storage, cfg.serverless)
  const store = new PgStore(pool, storage)
  const push = new PushService(cfg.firebaseServiceAccount, app.log, store, cfg.auth.jwtSecret, cfg.pushLegacyTopic)
  if (push.configured) store.onNewChapters((s, chapters) => push.newChapter(s, chapters))

  const redis = new Redis(cfg.redisUrl, {
    maxRetriesPerRequest: 1,
    enableOfflineQueue: false,
    connectTimeout: 2_000,
    retryStrategy: n => Math.min(n * 200, 3_000)
  })
  let lastRedisLog = 0
  redis.on('error', e => {
    if (Date.now() - lastRedisLog > 10_000) {
      lastRedisLog = Date.now()
      log.warn({ err: e.message }, 'redis error')
    }
  })
  const adapters = createProviders(cfg.providers)
  await Promise.all([
    Promise.race([new Promise(r => redis.once('ready', r)), new Promise(r => setTimeout(r, 3_000))]),
    store.syncProviders(adapters.map(a => ({ key: a.key, name: a.name, baseUrl: a.baseUrl })))
  ])

  const views = new ViewCounter(store, log, 15_000, cfg.serverless)
  const svc = new ScraperService({ adapters, cache: new Cache(redis, log), store, views, log, cfg })
  const warmer = new Warmer(svc, store, cfg.providers, log, { ...cfg.warmer, watchNew: push.configured }, storage)

  app.addHook('onSend', async (_req, reply, payload) => {
    applySecurityHeaders(reply)
    return payload
  })

  app.addHook('onSend', async (req, reply, payload) => {
    if (req.method !== 'GET' || reply.statusCode !== 200 || typeof payload !== 'string') return payload
    const etag = `W/"${createHash('sha1').update(payload).digest('base64url').slice(0, 22)}"`
    reply.header('etag', etag)
    if (req.headers['if-none-match'] === etag) {
      reply.code(304)
      return ''
    }
    return payload
  })
  await app.register(compress, { threshold: 1024, encodings: ['gzip', 'deflate'] })

  await app.register(rateLimit, {
    max: cfg.rateLimitMax,
    timeWindow: '1 minute',
    cache: 10_000,
    skipOnError: true,
    allowList: req => req.url.startsWith('/docs') || req.url === '/health'
  })

  if (docs) {
    const [{ default: swagger }, { default: swaggerUi }] = await Promise.all([import('@fastify/swagger'), import('@fastify/swagger-ui')])
    await app.register(swagger, {
      openapi: {
        info: {
          title: 'Unified Scraper API',
          version: '1.0.0',
          description:
            'Satu API untuk provider Shinigami, Lumos, dan Kiryuu dengan format data seragam.\n\n' +
            'Id unified: `<provider>:<id asli>`. Respons sukses: `{ data, meta }`. Error: `{ error: { code, message } }`.'
        },
        tags: [
          { name: 'catalog', description: 'Search, latest, popular, genre, pengumuman' },
          { name: 'series', description: 'Detail seri & daftar chapter' },
          { name: 'chapters', description: 'Gambar chapter' },
          { name: 'shop', description: 'Coins & Shop (alat bayar dalam app)' },
          { name: 'system', description: 'Health & status' }
        ]
      }
    })
    await app.register(swaggerUi, { routePrefix: '/docs' })
  }

  const auth = new AuthService(pool, cfg.auth, log)
  const coins = new CoinService(pool)
  const shop = new ShopService(pool)
  const hub = new Hub()
  const friends = new FriendService(pool, push, hub)
  hub.onPresence = (id, online) => void friends.presenceChanged(id, online)
  const xp = new XpService(pool, cfg.auth.ownerEmails, async ref => {
    try {
      const { provider, ref: id } = parseId(ref)
      if (await store.findChapter(provider, id)) return true
      if (await store.chapterLocal(provider, id)) return true
      // Tidak tersimpan (mis. sudah dibersihkan storage manager): tanya provider (hasilnya di-cache).
      const { data } = await svc.chapter(ref)
      return data.images.length > 0 || !!data.text?.length
    } catch {
      return false
    }
  })
  const comments = new CommentService(pool, xp, cfg.auth.ownerEmails, push)
  const stickers = new StickerService(pool)
  const chat = new ChatService(pool, cfg.auth.ownerEmails, xp, push, hub)
  const giveaways = new GiveawayService(pool)
  const champions = new SeasonChampions(pool, log, push)
  const reading = new ReadingService(pool)
  const announcements = new AnnouncementRepo(pool)
  const popups = new PopupRepo(pool)
  const premium = new PremiumService(pool)

  app.setErrorHandler((err: any, req, reply) => {
    let status = 500
    let code = 'INTERNAL_ERROR'
    let message = 'Internal server error'
    if (err instanceof AppError) {
      ;({ status, code, message } = err)
    } else if (err?.validation) {
      status = 400
      code = 'BAD_REQUEST'
      message = err.message
    } else if (err?.statusCode && err.statusCode < 500) {
      status = err.statusCode
      code = status === 429 ? 'RATE_LIMITED' : 'BAD_REQUEST'
      message = err.message
    } else {
      const db = dbErrorStatus(err)
      if (db) {
        ;({ status, code, message } = db)
        req.log.warn({ err: err?.message, pg: err?.code }, 'database error')
      } else {
        req.log.error({ err }, 'unhandled error')
      }
    }
    void reply.code(status).send({ error: { code, message } })
  })
  app.setNotFoundHandler((_req, reply) => {
    void reply.code(404).send({ error: { code: 'ROUTE_NOT_FOUND', message: 'Route not found' } })
  })

  if (!cfg.serverless) {
    const { default: websocket } = await import('@fastify/websocket')
    await app.register(websocket, { options: { maxPayload: 1024 } })
  }
  await app.register(systemRoutes, { store, redis, storage })
  await app.register(shareRoutes)
  await app.register(
    async v1 => {
      await v1.register(catalogRoutes, { svc })
      await v1.register(seriesRoutes, { svc, auth })
      await v1.register(authRoutes, { auth, storage, xp, hub })
      await v1.register(commentRoutes, { auth, comments })
      await v1.register(stickerRoutes, { stickers })
      await v1.register(chatRoutes, { auth, chat, giveaways })
      await v1.register(giveawayRoutes, { auth, chat, giveaways })
      await v1.register(eventRoutes, { auth, events: new EventService(pool) })
      await v1.register(redeemRoutes, { auth, redeem: new RedeemService(pool) })
      await v1.register(downloadRoutes, { auth, quota: new DownloadQuotaService(pool) })
      await v1.register(xpRoutes, { auth, xp })
      await v1.register(coinRoutes, { auth, coins })
      v1.get('/push/topic', { config: { rateLimit: { max: 30, timeWindow: '1 minute' } }, schema: { tags: ['auth'], summary: 'Topic push pribadi akun ini (wajib login)' } }, async (req, reply) => {
        const me = await auth.me(req.headers.authorization)
        void reply.header('cache-control', 'private, no-store')
        return { data: { topic: push.userTopic(me.id) } }
      })
      await v1.register(friendRoutes, { auth, friends })
      if (!cfg.serverless) await v1.register(wsRoutes, { auth, hub, friends })
      await v1.register(shopRoutes, { auth, shop })
      await v1.register(championRoutes, { champions, cronSecret: cfg.storage.cronSecret })
      await v1.register(premiumRoutes, { auth, premium })
      await v1.register(readingRoutes, { auth, reading })
      await v1.register(libraryRoutes, { auth, library: new LibraryService(pool) })
      await v1.register(announcementRoutes, { repo: announcements })
      await v1.register(popupRoutes, { repo: popups })
      await v1.register(notificationRoutes, { auth, notifications: new NotificationService(pool) })
      await v1.register(storageRoutes, { auth, storage, adminToken: cfg.adminToken, cronSecret: cfg.storage.cronSecret })
      await v1.register(adminShopRoutes, { auth, coins, shop })
      await v1.register(adminRoutes, { auth, store, announcements, popups, svc, push, stickers, adminToken: cfg.adminToken, ownerEmails: cfg.auth.ownerEmails })
    },
    { prefix: '/v1' }
  )

  if (cfg.telegram.token && !cfg.telegram.adminIds.length) log.warn('TELEGRAM_BOT_TOKEN terisi tapi TELEGRAM_ADMIN_IDS kosong/tidak valid: bot Telegram tidak dijalankan')
  const tg = cfg.telegram.token && cfg.telegram.adminIds.length
    ? new TelegramBot({ token: cfg.telegram.token, adminIds: cfg.telegram.adminIds, backupDir: cfg.storage.backup.dir, ownerEmails: cfg.auth.ownerEmails, backupEveryMs: cfg.telegram.backupEveryMs }, { pool, store, announcements, popups, storage, redis, log })
    : undefined

  if (cfg.serverless && tg) {
    app.post('/v1/internal/telegram', { schema: { hide: true }, config: { rateLimit: false } }, async (req, reply) => {
      if (req.headers['x-telegram-bot-api-secret-token'] !== tg.webhookSecret) return reply.code(401).send({ ok: false })
      await tg.handleUpdate(req.body)
      return { ok: true }
    })
  }

  app.addHook('onReady', async () => {
    if (cfg.serverless) {
      const host = process.env.PUBLIC_URL?.replace(/\/$/, '') || (process.env.VERCEL_PROJECT_PRODUCTION_URL ? `https://${process.env.VERCEL_PROJECT_PRODUCTION_URL}` : '')
      if (tg && host) void tg.ensureWebhook(`${host}/v1/internal/telegram`).catch(e => log.warn({ err: (e as Error).message }, 'telegram webhook gagal'))
      else if (tg) log.warn('telegram: isi PUBLIC_URL agar webhook bisa dipasang')
      return
    }
    views.start()
    storage.start()
    champions.start()
    if (cfg.warmer.enabled) warmer.start()
    tg?.start()
  })
  app.addHook('onClose', async () => {
    hub.closeAll()
    tg?.stop()
    warmer.stop()
    storage.stop()
    champions.stop()
    await views.stop()
    await pool.end().catch(() => {})
    redis.disconnect()
  })

  return app
}
