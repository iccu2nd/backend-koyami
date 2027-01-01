import type { Pool } from 'pg'
import { ValidationError } from '../core/errors.js'
import { isPremiumSql, premiumCoins, premiumXp, visibleFrame } from '../core/premium.js'
import { PROVIDER_KEYS, type ProviderKey } from '../core/types.js'
import { CHAPTER_COIN_MIN_SECS, COIN_REWARDS, MAX_COINS, chapterCoins, streakBonus } from '../core/coins.js'
import { applyShields } from './shield.js'
import { inTx } from './coins.js'
import { CLIENT_KINDS, XP_RULES, levelFor, streakOf, seasonWindow, type Streak, type XpKind } from '../core/xp.js'

const REF_RE = /^[a-z0-9_-]{2,20}:[^\s]{1,300}$/i
const wibDay = (now = Date.now()) => new Date(now + 7 * 3600_000).toISOString().slice(0, 10)

const COIN_SQL = `WITH u AS (SELECT id, coins FROM users WHERE id = $1::int FOR UPDATE),
 ins AS (
   INSERT INTO coin_transactions (user_id, delta, balance, kind, ref, note)
   SELECT u.id, $2::bigint, u.coins + $2::bigint, $3::text, $4::text, $5::text FROM u WHERE u.coins + $2::bigint <= $6::bigint
   ON CONFLICT DO NOTHING RETURNING delta
 )
 UPDATE users SET coins = coins + (SELECT delta FROM ins) WHERE id = $1::int AND EXISTS (SELECT 1 FROM ins) RETURNING (SELECT delta FROM ins) AS gained`

const CHAPTER_COIN_SQL = `WITH u AS (SELECT id, coins, ${isPremiumSql()} AS prem FROM users WHERE id = $1::int FOR UPDATE),
 d AS (SELECT u.id, u.coins, u.prem, (SELECT COALESCE(SUM(t.delta), 0) FROM coin_transactions t
        WHERE t.user_id = u.id AND t.kind = 'chapter' AND t.created_at >= date_trunc('day', now() AT TIME ZONE 'Asia/Jakarta') AT TIME ZONE 'Asia/Jakarta') AS got FROM u),
 a AS (SELECT d.id, d.coins, LEAST(
        CASE WHEN d.got < (CASE WHEN d.prem THEN $8::bigint ELSE $7::bigint END)
             THEN LEAST(CASE WHEN d.prem THEN $6::bigint ELSE $2::bigint END, (CASE WHEN d.prem THEN $8::bigint ELSE $7::bigint END) - d.got)
             ELSE CASE WHEN d.prem THEN 2 ELSE 1 END END,
        (CASE WHEN d.prem THEN $10::bigint ELSE $9::bigint END) - d.got) AS amt FROM d),
 ins AS (
   INSERT INTO coin_transactions (user_id, delta, balance, kind, ref, note)
   SELECT a.id, a.amt, a.coins + a.amt, 'chapter', $3::text, 'Membaca chapter' FROM a
   WHERE a.amt > 0 AND a.coins + a.amt <= $4::bigint
     AND EXISTS (SELECT 1 FROM xp_events WHERE user_id = $1::int AND kind = 'read' AND ref = $3::text AND created_at <= now() - ($5::int * interval '1 second'))
     AND NOT EXISTS (SELECT 1 FROM coin_transactions WHERE user_id = $1::int AND kind = 'chapter' AND created_at > now() - interval '10 seconds')
   ON CONFLICT DO NOTHING RETURNING delta
 )
 UPDATE users SET coins = coins + (SELECT delta FROM ins) WHERE id = $1::int AND EXISTS (SELECT 1 FROM ins) RETURNING (SELECT delta FROM ins) AS gained`

const BOARD_TTL_MS = 8_000
const BOARD_CACHE_MAX = 200
const TOP_TTL_MS = 30_000

export class XpService {
  private readonly boardCache = new Map<string, { until: number; p: Promise<Leaderboard> }>()
  private top?: { until: number; season: number; p: Promise<Map<number, number>> }

  constructor(
    private readonly pool: Pool,
    private readonly ownerEmails: string[] = [],
    /** true bila chapter benar-benar ada; mencegah id karangan dipakai memanen XP/Coins. */
    private readonly chapterExists?: (ref: string) => Promise<boolean>
  ) {}

  invalidate(): void {
    this.boardCache.clear()
    this.top = undefined
  }

  async award(userId: number, kind: XpKind, ref: string): Promise<number> {
    const rule = XP_RULES[kind]
    const { rows } = await this.pool.query(
      `WITH p AS (
         SELECT ${isPremiumSql()} AS active FROM users WHERE id = $1::int
       ), ins AS (
         INSERT INTO xp_events (user_id, kind, ref, xp)
         SELECT $1::int, $2::text, $3::text, CASE WHEN (SELECT active FROM p) THEN $6::int ELSE $4::int END
         WHERE (SELECT count(*) FROM xp_events WHERE user_id = $1::int AND kind = $2::text AND day = ((now() AT TIME ZONE 'Asia/Jakarta')::date)) < $5::int
         ON CONFLICT (user_id, kind, ref) DO NOTHING
         RETURNING xp
       )
       UPDATE users SET xp = xp + (SELECT xp FROM ins) WHERE id = $1::int AND EXISTS (SELECT 1 FROM ins) RETURNING (SELECT xp FROM ins) AS gained`,
      [userId, kind, ref, rule.xp, rule.perDay, premiumXp(rule.xp)]
    )
    const gained = rows.length ? Number(rows[0].gained ?? rule.xp) : 0
    return gained
  }

  async awardCoins(userId: number, amount: number, kind: 'daily' | 'readday' | 'streak', ref: string, note: string): Promise<number> {
    if (amount <= 0) return 0
    try {
      const { rows } = await this.pool.query(COIN_SQL, [userId, amount, kind, ref, note, MAX_COINS])
      return rows.length ? Number(rows[0].gained ?? 0) || 0 : 0
    } catch {
      return 0
    }
  }

  private async isPremium(userId: number): Promise<boolean> {
    try {
      const { rows } = await this.pool.query(`SELECT ${isPremiumSql()} AS p FROM users WHERE id = $1::int`, [userId])
      return rows[0]?.p === true
    } catch {
      return false
    }
  }

  private async awardChapterCoins(userId: number, ref: string): Promise<number> {
    try {
      const base = chapterCoins()
      const { chapterDailySoft: soft, chapterDailyCap: cap } = COIN_REWARDS
      // Kunci baris user dulu: tanpa ini request paralel membaca total hari ini yang sama dan menembus batas.
      const { rows } = await inTx(this.pool, async c => {
        await c.query('SELECT 1 FROM users WHERE id = $1 FOR UPDATE', [userId])
        return c.query(CHAPTER_COIN_SQL, [userId, base, ref, MAX_COINS, CHAPTER_COIN_MIN_SECS, premiumCoins(base), soft, premiumCoins(soft), cap, premiumCoins(cap)])
      })
      return rows.length ? Number(rows[0].gained ?? 0) || 0 : 0
    } catch {
      return 0
    }
  }

  async report(userId: number, type: unknown, ref: unknown): Promise<number> {
    return (await this.reportFull(userId, type, ref)).gained
  }

  async reportFull(userId: number, type: unknown, ref: unknown): Promise<{ gained: number; coins: number }> {
    if (!CLIENT_KINDS.includes(type as never)) throw new ValidationError('Jenis aktivitas tidak valid')
    const kind = type as (typeof CLIENT_KINDS)[number]
    if (kind === 'daily') {
      const day = wibDay()
      const gained = await this.award(userId, 'daily', day)
      const coins = await this.awardCoins(userId, (await this.isPremium(userId)) ? premiumCoins(COIN_REWARDS.daily) : COIN_REWARDS.daily, 'daily', day, 'Bonus buka app harian')
      return { gained, coins }
    }
    if (typeof ref !== 'string' || !REF_RE.test(ref) || !PROVIDER_KEYS.includes(ref.split(':')[0] as ProviderKey)) throw new ValidationError('Referensi tidak valid')
    if ((kind === 'read' || kind === 'readdone') && this.chapterExists && !(await this.chapterExists(ref))) return { gained: 0, coins: 0 }
    if (kind === 'readdone') return { gained: 0, coins: await this.awardChapterCoins(userId, ref) }
    let coins = 0
    if (kind === 'read' && (await this.markReadDay(userId))) {
      const day = wibDay()
      coins += await this.awardCoins(userId, (await this.isPremium(userId)) ? premiumCoins(COIN_REWARDS.readday) : COIN_REWARDS.readday, 'readday', day, 'Membaca hari ini')
      const bonus = streakBonus((await this.streak(userId)).current)
      if (bonus) coins += await this.awardCoins(userId, bonus, 'streak', day, 'Bonus streak membaca')
    }
    return { gained: await this.award(userId, kind, ref), coins }
  }

  private async markReadDay(userId: number): Promise<boolean> {
    await applyShields(this.pool, userId)
    const res = await this.pool.query(
      `INSERT INTO read_days (user_id, day) VALUES ($1::int, (now() AT TIME ZONE 'Asia/Jakarta')::date) ON CONFLICT DO NOTHING`,
      [userId]
    )
    return res?.rowCount === 1
  }

  async streak(userId: number, now = Date.now()): Promise<Streak> {
    await applyShields(this.pool, userId)
    const { rows } = await this.pool.query(
      `SELECT to_char(day, 'YYYY-MM-DD') AS d FROM read_days WHERE user_id = $1::int ORDER BY day DESC LIMIT 1000`,
      [userId]
    )
    return streakOf(rows.map((r: { d: string }) => r.d), now)
  }

  async leaderboard(meId: number | null, limit = 50, now = Date.now(), scope: BoardScope = 'season'): Promise<Leaderboard> {
    const win = seasonWindow(now)
    const key = `${scope}|${win.startDay}|${limit}|${meId ?? 0}`
    const hit = this.boardCache.get(key)
    const t = Date.now()
    if (hit && t < hit.until) return hit.p
    const p = scope === 'all' ? this.computeAllTimeBoard(meId, limit, now) : this.computeBoard(meId, limit, now, win)
    this.boardCache.set(key, { until: t + BOARD_TTL_MS, p })
    p.catch(() => this.boardCache.delete(key))
    if (this.boardCache.size > BOARD_CACHE_MAX) for (const [k, v] of this.boardCache) if (t >= v.until || this.boardCache.size > BOARD_CACHE_MAX) this.boardCache.delete(k)
    return p
  }

  topThree(now = Date.now()): Promise<Map<number, number>> {
    const win = seasonWindow(now)
    const t = Date.now()
    if (this.top && this.top.season === win.season && t < this.top.until) return this.top.p
    const p = this.pool
      .query(
        `WITH w AS (
           SELECT e.user_id, sum(e.xp)::int AS wxp, max(e.created_at) AS last_at
             FROM xp_events e WHERE e.day >= $1::date GROUP BY e.user_id
         )
         SELECT w.user_id, row_number() OVER (ORDER BY w.wxp DESC, w.last_at ASC, w.user_id ASC)::int AS rank
           FROM w JOIN users u ON u.id = w.user_id WHERE u.banned_at IS NULL AND NOT u.is_dev
          ORDER BY rank LIMIT 3`,
        [win.startDay]
      )
      .then(({ rows }) => new Map<number, number>(rows.map((r: { user_id: unknown; rank: unknown }) => [Number(r.user_id), Number(r.rank)])))
    this.top = { until: t + TOP_TTL_MS, season: win.season, p }
    p.catch(() => {
      if (this.top?.p === p) this.top = undefined
    })
    return p
  }

  private async computeBoard(meId: number | null, limit: number, now: number, win: ReturnType<typeof seasonWindow>): Promise<Leaderboard> {
    const { rows } = await this.pool.query(
      `WITH w AS (
         SELECT e.user_id, sum(e.xp)::int AS wxp, max(e.created_at) AS last_at
           FROM xp_events e WHERE e.day >= $1::date GROUP BY e.user_id
       ), r AS (
         SELECT w.user_id, w.wxp, u.username, u.display_name, u.xp, u.email, u.verified, ${isPremiumSql('u')} AS premium, u.frame, u.owned_styles, u.verified_hidden,
                CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END AS avatar_v,
                row_number() OVER (ORDER BY w.wxp DESC, w.last_at ASC, w.user_id ASC)::int AS rank
           FROM w JOIN users u ON u.id = w.user_id WHERE u.banned_at IS NULL AND NOT u.is_dev
       )
       SELECT r.*, (SELECT count(*) FROM r)::int AS total FROM r WHERE r.rank <= $2::int OR r.user_id = $3::int ORDER BY r.rank`,
      [win.startDay, limit, meId ?? 0]
    )
    const toEntry = (r: Record<string, unknown>) => this.toEntry(r)
    const all = rows.map(toEntry)
    const mine = meId ? all.find(e => e.id === meId) : undefined
    return {
      season: win.season,
      weekStart: win.startAt,
      resetAt: win.endAt,
      now,
      total: rows.length ? Number(rows[0].total) : 0,
      items: all.filter(e => e.rank <= limit),
      me: mine ? { rank: mine.rank, weekXp: mine.weekXp, xp: mine.xp } : null
    }
  }

  private toEntry(r: Record<string, unknown>): RankEntry {
    const email = String(r.email ?? '').toLowerCase()
    const isOwner = !!email && this.ownerEmails.includes(email)
    const xp = Number(r.xp ?? 0)
    return {
      rank: Number(r.rank),
      id: Number(r.user_id),
      username: String(r.username),
      displayName: String(r.display_name ?? ''),
      avatarV: Number(r.avatar_v ?? 0),
      level: levelFor(xp).level,
      xp,
      verified: (r.verified === true || isOwner) && r.verified_hidden !== true,
      isOwner,
      premium: r.premium === true,
      frame: visibleFrame(r.premium === true, r.frame, r.owned_styles),
      weekXp: Number(r.wxp ?? 0)
    }
  }

  private async computeAllTimeBoard(meId: number | null, limit: number, now: number): Promise<Leaderboard> {
    const { rows } = await this.pool.query(
      `WITH r AS (
         SELECT u.id AS user_id, u.xp, u.username, u.display_name, u.email, u.verified, ${isPremiumSql('u')} AS premium, u.frame, u.owned_styles, u.verified_hidden,
                CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END AS avatar_v,
                row_number() OVER (ORDER BY u.xp DESC, u.id ASC)::int AS rank
           FROM users u WHERE u.banned_at IS NULL AND NOT u.is_dev AND u.xp > 0
       )
       SELECT r.*, (SELECT count(*) FROM r)::int AS total FROM r WHERE r.rank <= $1::int OR r.user_id = $2::int ORDER BY r.rank`,
      [limit, meId ?? 0]
    )
    const all = rows.map((r: Record<string, unknown>) => this.toEntry(r))
    const mine = meId ? all.find((e: RankEntry) => e.id === meId) : undefined
    return {
      season: seasonWindow(now).season,
      weekStart: 0,
      resetAt: 0,
      now,
      total: rows.length ? Number(rows[0].total) : 0,
      items: all.filter((e: RankEntry) => e.rank <= limit),
      me: mine ? { rank: mine.rank, weekXp: 0, xp: mine.xp } : null
    }
  }
}

export type BoardScope = 'season' | 'all'

interface RankEntry {
  rank: number
  id: number
  username: string
  displayName: string
  avatarV: number
  level: number
  xp: number
  verified: boolean
  isOwner: boolean
  premium: boolean
  frame: string
  weekXp: number
}

interface Leaderboard {
  season: number
  weekStart: number
  resetAt: number
  now: number
  total: number
  items: RankEntry[]
  me: { rank: number; weekXp: number; xp: number } | null
}

export async function withTopRank<T extends { user: { id: number; topRank?: number } }>(xp: Pick<XpService, 'topThree'> | undefined, items: T[]): Promise<T[]> {
  if (!items.length || typeof xp?.topThree !== 'function') return items
  try {
    const top = await xp.topThree()
    for (const it of items) {
      const r = top.get(it.user.id)
      if (r) it.user.topRank = r
    }
  } catch {
  }
  return items
}
