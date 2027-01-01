import { parseTrustProxy } from './core/security.js'
import { PROVIDER_KEYS } from './core/types.js'

const env = process.env
const min = (n: number) => n * 60_000
const hour = (n: number) => n * 3_600_000
const positive = (v: string | undefined, fallback: number) => {
  const n = Number(v)
  return v !== undefined && v.trim() !== '' && Number.isFinite(n) && n > 0 ? n : fallback
}

const serverless = env.VERCEL === '1'

export const config = {
  serverless,
  port: Number(env.PORT) || 3000,
  host: '0.0.0.0',
  logLevel: 'info',
  trustProxy: parseTrustProxy(env.TRUST_PROXY),
  databaseUrl: env.DATABASE_URL ?? 'postgres://scraper:scraper@localhost:5432/scraper',
  redisUrl: env.REDIS_URL ?? 'redis://localhost:6379',
  adminToken: env.ADMIN_TOKEN ?? '',
  downloadQuota: { limit: Math.floor(positive(env.DL_QUOTA_LIMIT, 20)), period: ['day', 'week', 'month'].includes(env.DL_QUOTA_PERIOD ?? '') ? (env.DL_QUOTA_PERIOD as string) : 'day' },
  telegram: {
    token: (env.TELEGRAM_BOT_TOKEN ?? '').trim().replace(/^["']|["']$/g, '').replace(/^bot(?=\d+:)/i, ''),
    backupEveryMs: Number(env.TELEGRAM_BACKUP_HOURS ?? 12) * 3_600_000,
    adminIds: (env.TELEGRAM_ADMIN_IDS ?? '').split(',').map((s: string) => Number(s.replace(/["'\s]/g, ''))).filter((n: number) => Number.isInteger(n) && n > 0)
  },
  firebaseServiceAccount: env.FIREBASE_SERVICE_ACCOUNT ?? '',
  pushLegacyTopic: env.PUSH_LEGACY_TOPIC !== '0',
  auth: {
    jwtSecret: env.JWT_SECRET ?? '',
    tokenTtlSec: 90 * 24 * 3600,
    googleClientId: env.GOOGLE_CLIENT_ID ?? '',
    ownerEmails: (env.OWNER_EMAILS ?? '').split(',').map(s => s.trim().toLowerCase()).filter(Boolean),
    devEmails: (env.DEV_EMAILS ?? '').split(',').map(s => s.trim().toLowerCase()).filter(Boolean),
  },
  storage: {
    enabled: env.STORAGE_MANAGER !== '0',
    limitBytes: positive(env.STORAGE_LIMIT_MB, 200) * 1_000_000,
    // Pesan chat teman yang disimpan per percakapan; DM_KEEP=0 mematikan pembersihan.
    dmKeep: env.DM_KEEP?.trim() === '0' ? 0 : Math.floor(positive(env.DM_KEEP, 500)),
    thresholds: { notice: 0.7, warning: 0.8, high: 0.9, critical: 0.95 },
    sampleTtlMs: 30_000,
    checkEveryMs: min(60),
    routineEveryMs: hour(6),
    pressureEveryMs: min(30),
    cronSecret: env.CRON_SECRET ?? '',
    backup: {
      enabled: !serverless && env.BACKUP_ENABLED !== '0',
      dir: env.BACKUP_DIR ?? 'backups',
      everyMs: hour(24 * 7),
      firstDelayMs: min(3),
      keepDaily: positive(env.BACKUP_KEEP_DAILY, 7),
      keepWeekly: positive(env.BACKUP_KEEP_WEEKLY, 4)
    }
  },
  pgPoolMax: serverless ? 2 : 10,
  autoMigrate: !serverless,
  providers: [...PROVIDER_KEYS],
  rateLimitMax: 300,
  aggregateTimeoutMs: 5000,
  listGraceMs: 900,
  searchGraceMs: 1200,
  searchTimeoutMs: 6000,
  prefetchNextChapter: true,
  primaryTimeoutMs: 10000,
  warmer: {
    enabled: true,
    intervalMs: min(30),
    enrich: 5,
    maintainEvery: 4,
    crawl: { pages: 3, catalogPages: 5, genrePages: 1, size: 30, firstDelayMs: min(10), everyMs: hour(72), enrich: 10, seeds: ['action', 'adventure', 'comedy', 'drama', 'fantasy', 'horror', 'isekai', 'martial arts', 'mystery', 'romance', 'school life', 'sci-fi', 'slice of life', 'supernatural'] }
  },
  ttl: {
    search: { fresh: min(5), stale: hour(1) },
    latest: { fresh: min(10), stale: hour(1) },
    detail: { fresh: hour(2), stale: hour(24 * 7) },
    chapter: { fresh: hour(6), stale: hour(24 * 7) },
    db: { fresh: min(10), stale: hour(1) },
    genres: { fresh: min(15), stale: hour(2) }
  }
}
export type Config = typeof config
export type StorageConfig = Config['storage']
