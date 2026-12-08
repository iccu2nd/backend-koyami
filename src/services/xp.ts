import type { Pool } from 'pg'
import { ValidationError } from '../core/errors.js'
import { isPremiumSql, premiumCoins, premiumXp, visibleFrame } from '../core/premium.js'
import { PROVIDER_KEYS, type ProviderKey } from '../core/types.js'
import { CHAPTER_COIN_MIN_SECS, COIN_REWARDS, MAX_COINS, chapterCoins, streakBonus } from '../core/coins.js'
import { CLIENT_KINDS, XP_RULES, levelFor, streakOf, seasonWindow, type Streak, type XpKind } from '../core/xp.js'

const REF_RE = /^[a-z0-9_-]{2,20}:[^\s]{1,300}$/i
/** Tanggal hari ini di WIB (UTC+7), dipakai sebagai ref untuk bonus harian. */
const wibDay = (now = Date.now()) => new Date(now + 7 * 3600_000).toISOString().slice(0, 10)

/** Pemberian XP: tiap (user, jenis, ref) hanya sekali + batas harian per jenis; dicatat di xp_events. */
/** Kredit Coins sekali jalan (atomik): kunci baris user, catat di buku besar (unik per user+kind+ref), lalu naikkan saldo. Mengembalikan Coins yang didapat (0 = sudah pernah). */
const COIN_SQL = `WITH u AS (SELECT id, coins FROM users WHERE id = $1::int FOR UPDATE),
 ins AS (
   INSERT INTO coin_transactions (user_id, delta, balance, kind, ref, note)
   SELECT u.id, $2::bigint, u.coins + $2::bigint, $3::text, $4::text, $5::text FROM u WHERE u.coins + $2::bigint <= $6::bigint
   ON CONFLICT DO NOTHING RETURNING delta
 )
 UPDATE users SET coins = coins + (SELECT delta FROM ins) WHERE id = $1::int AND EXISTS (SELECT 1 FROM ins) RETURNING (SELECT delta FROM ins) AS gained`

/**
 * Coins per chapter selesai dibaca: sekali per (akun, chapter), TANPA batas harian. Syarat: app sudah melapor mulai membaca chapter itu (`read` di xp_events)
 * minimal $5 detik yang lalu, jadi lapor "selesai" langsung tanpa membaca tidak dihitung. Premium: hadiah lebih besar ($6).
 */
const CHAPTER_COIN_SQL = `WITH u AS (SELECT id, coins, ${isPremiumSql()} AS prem FROM users WHERE id = $1::int FOR UPDATE),
 a AS (SELECT u.id, u.coins, CASE WHEN u.prem THEN $6::bigint ELSE $2::bigint END AS amt FROM u),
 ins AS (
   INSERT INTO coin_transactions (user_id, delta, balance, kind, ref, note)
   SELECT a.id, a.amt, a.coins + a.amt, 'chapter', $3::text, 'Membaca chapter' FROM a
   WHERE a.coins + a.amt <= $4::bigint
     AND EXISTS (SELECT 1 FROM xp_events WHERE user_id = $1::int AND kind = 'read' AND ref = $3::text AND created_at <= now() - ($5::int * interval '1 second'))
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
    private readonly ownerEmails: string[] = []
  ) {}

  /** Buang cache papan peringkat & 3 teratas (mis. setelah akun dihapus) supaya akun itu tidak tampil sampai cache kedaluwarsa. */
  invalidate(): void {
    this.boardCache.clear()
    this.top = undefined
  }

  /**
   * Beri XP bila belum pernah & kuota harian belum habis. Mengembalikan XP yang didapat (0 = tidak ada).
   * Premium aktif mendapat XP lebih besar (lihat PREMIUM_XP_MULT); kuota harian per jenis tetap sama untuk semua.
   */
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

  /** Beri Coins (sekali per user+kind+ref). Mengembalikan Coins yang didapat; gagal = 0 (Coins tidak boleh menggagalkan XP/streak). */
  async awardCoins(userId: number, amount: number, kind: 'daily' | 'readday' | 'streak', ref: string, note: string): Promise<number> {
    if (amount <= 0) return 0
    try {
      const { rows } = await this.pool.query(COIN_SQL, [userId, amount, kind, ref, note, MAX_COINS])
      return rows.length ? Number(rows[0].gained ?? 0) || 0 : 0
    } catch {
      return 0
    }
  }

  /** Premium sedang aktif? (dipakai bonus Coins; dipanggil paling banyak sekali per hari per jenis hadiah) */
  private async isPremium(userId: number): Promise<boolean> {
    try {
      const { rows } = await this.pool.query(`SELECT ${isPremiumSql()} AS p FROM users WHERE id = $1::int`, [userId])
      return rows[0]?.p === true
    } catch {
      return false
    }
  }

  /** Coins untuk satu chapter yang selesai dibaca (acak 3–5, sekali per chapter, tanpa batas harian; Premium x1,5). Gagal / belum memenuhi syarat = 0. */
  private async awardChapterCoins(userId: number, ref: string): Promise<number> {
    try {
      const base = chapterCoins()
      const { rows } = await this.pool.query(CHAPTER_COIN_SQL, [userId, base, ref, MAX_COINS, CHAPTER_COIN_MIN_SECS, premiumCoins(base)])
      return rows.length ? Number(rows[0].gained ?? 0) || 0 : 0
    } catch {
      return 0
    }
  }

  /** Laporan dari app (baca chapter, tambah pustaka, buka harian). Jenis & ref divalidasi. Mengembalikan XP yang didapat. */
  async report(userId: number, type: unknown, ref: unknown): Promise<number> {
    return (await this.reportFull(userId, type, ref)).gained
  }

  /** Seperti [report], plus `coins` = Coins yang didapat dari laporan ini (buka harian, hari baca pertama, bonus streak, chapter selesai dibaca). */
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
    // App menyatakan chapter selesai dibaca: hanya Coins chapter (XP & streak sudah dihitung lewat `read`).
    if (kind === 'readdone') return { gained: 0, coins: await this.awardChapterCoins(userId, ref) }
    let coins = 0
    // streak naik walau XP-nya 0 (chapter lama / kuota habis)
    if (kind === 'read' && (await this.markReadDay(userId))) {
      const day = wibDay()
      coins += await this.awardCoins(userId, (await this.isPremium(userId)) ? premiumCoins(COIN_REWARDS.readday) : COIN_REWARDS.readday, 'readday', day, 'Membaca hari ini')
      const bonus = streakBonus((await this.streak(userId)).current)
      if (bonus) coins += await this.awardCoins(userId, bonus, 'streak', day, 'Bonus streak membaca')
    }
    return { gained: await this.award(userId, kind, ref), coins }
  }

  /** Catat bahwa pengguna membaca hari ini (WIB); aman dipanggil berulang. */
  private async markReadDay(userId: number): Promise<boolean> {
    const res = await this.pool.query(
      `INSERT INTO read_days (user_id, day) VALUES ($1::int, (now() AT TIME ZONE 'Asia/Jakarta')::date) ON CONFLICT DO NOTHING`,
      [userId]
    )
    return res?.rowCount === 1 // true = hari baca baru (pertama hari ini)
  }

  /** Streak membaca pengguna saat ini. */
  async streak(userId: number, now = Date.now()): Promise<Streak> {
    const { rows } = await this.pool.query(
      `SELECT to_char(day, 'YYYY-MM-DD') AS d FROM read_days WHERE user_id = $1::int ORDER BY day DESC LIMIT 1000`,
      [userId]
    )
    return streakOf(rows.map((r: { d: string }) => r.d), now)
  }

  /**
   * Papan peringkat XP season (60 hari ≈ 2 bulan, ganti 00.00 WIB): jumlah XP dari buku besar `xp_events` pada season berjalan.
   * Seri skor: yang lebih dulu mencapai skor itu di atas. Akun yang diblokir tidak ikut. `meId` (opsional) → posisi peminta, walau di luar `limit`.
   * `scope = 'all'` → papan level sepanjang waktu (urut total XP = urut level), tanpa reset; lihat [computeAllTimeBoard].
   */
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

  /**
   * Tiga teratas papan season: id pengguna -> peringkat (1-3). Dipakai untuk tag juara di komentar, chat, dan profil.
   * Urutan & aturan sama persis dengan [leaderboard] (akun diblokir tidak ikut). Di-cache 30 detik, ganti season = hitung ulang.
   */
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
           FROM w JOIN users u ON u.id = w.user_id WHERE u.banned_at IS NULL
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
           FROM w JOIN users u ON u.id = w.user_id WHERE u.banned_at IS NULL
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

  /**
   * Papan level sepanjang waktu: semua akun (tidak diblokir) dengan total XP > 0, urut total XP terbanyak (level ikut urutan XP).
   * Seri: id lebih kecil (akun lebih lama) di atas. Tidak ada reset: `weekStart`/`resetAt` = 0.
   */
  private async computeAllTimeBoard(meId: number | null, limit: number, now: number): Promise<Leaderboard> {
    const { rows } = await this.pool.query(
      `WITH r AS (
         SELECT u.id AS user_id, u.xp, u.username, u.display_name, u.email, u.verified, ${isPremiumSql('u')} AS premium, u.frame, u.owned_styles, u.verified_hidden,
                CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END AS avatar_v,
                row_number() OVER (ORDER BY u.xp DESC, u.id ASC)::int AS rank
           FROM users u WHERE u.banned_at IS NULL AND u.xp > 0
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

/** `season` = XP season berjalan (reset tiap 60 hari); `all` = level / total XP sepanjang waktu. */
export type BoardScope = 'season' | 'all'

interface RankEntry {
  rank: number
  id: number
  username: string
  displayName: string
  avatarV: number
  level: number
  /** total XP seumur akun (dasar level) */
  xp: number
  verified: boolean
  isOwner: boolean
  premium: boolean
  /** frame avatar yang boleh tampil (kosong = tanpa frame) */
  frame: string
  /** XP season berjalan (0 pada papan `all`) */
  weekXp: number
}

interface Leaderboard {
  /** nomor season berjalan */
  season: number
  /** awal season (00.00 WIB), epoch ms. Nama field `week*` dipertahankan demi kompatibilitas app lama */
  weekStart: number
  /** waktu ganti season berikutnya (00.00 WIB), epoch ms */
  resetAt: number
  /** jam server saat dihitung, epoch ms (untuk hitung mundur tanpa bergantung jam perangkat) */
  now: number
  /** jumlah pengguna yang punya XP season ini */
  total: number
  items: RankEntry[]
  /** posisi peminta bila login & sudah punya XP season ini */
  me: { rank: number; weekXp: number; xp: number } | null
}

/** Pasang `topRank` (1-3) pada pengguna di daftar; yang di luar 3 besar dibiarkan tanpa field. Hanya hiasan: gagal = daftar apa adanya. */
export async function withTopRank<T extends { user: { id: number; topRank?: number } }>(xp: Pick<XpService, 'topThree'> | undefined, items: T[]): Promise<T[]> {
  if (!items.length || typeof xp?.topThree !== 'function') return items
  try {
    const top = await xp.topThree()
    for (const it of items) {
      const r = top.get(it.user.id)
      if (r) it.user.topRank = r
    }
  } catch {
    /* tag hanya hiasan; jangan gagalkan daftar */
  }
  return items
}
