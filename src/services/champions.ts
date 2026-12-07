import type { FastifyBaseLogger } from 'fastify'
import type { Pool } from 'pg'
import { COIN_REWARDS } from '../core/coins.js'
import { seasonWindow } from '../core/xp.js'

/** Pengirim push juara (diimplementasi PushService). Mengembalikan true bila benar-benar terkirim. */
export interface ChampionNotifier {
  readonly configured: boolean
  champion(userId: number, rank: number, seasonXp: number, season: number): Promise<boolean>
  /** Opsional: push massal / personal season. `ready()` false = push mati, jangan menandai pengumuman sebagai terkirim. */
  ready?(): Promise<boolean>
  seasonStart?(season: number): Promise<boolean>
  seasonEnding?(userId: number, season: number, rank: number, gap: number, daysLeft: number): Promise<boolean>
}

export interface ChampionHistory {
  /** jumlah season menjadi juara 1 / 2 / 3 */
  first: number
  second: number
  third: number
  /** juara terbaru dulu (maks. 8): `weekStart` = awal season itu, 00.00 WIB (epoch ms); `weekXp` = XP season (nama `week*` demi kompatibilitas app lama) */
  recent: { season: number; weekStart: number; rank: number; weekXp: number }[]
  /** jumlah season yang diikuti (lencana "Veteran"): XP >= MIN_PARTICIPANT_XP atau Top 3 */
  played: number
}

export interface FinalizeResult {
  /** season yang dibekukan (0 = belum ada season yang selesai) */
  season: number
  /** juara baru yang dicatat (0 = season itu sudah dibekukan sebelumnya atau tak ada XP) */
  inserted: number
  /** push terkirim pada putaran ini */
  notified: number
}

const TICK_MS = 10 * 60_000
const FIRST_TICK_MS = 30_000
/** Push yang gagal dicoba lagi sampai sejauh ini sejak juara dicatat; lewat itu dianggap basi. */
const RETRY_WINDOW = '3 days'
/** XP minimum di satu season supaya dihitung "ikut" (lencana Veteran); Top 3 selalu dihitung. */
export const MIN_PARTICIPANT_XP = 50
const DAY_MS = 86_400_000
/** Push "segera berakhir" dikirim saat sisa waktu <= ini; "season dimulai" hanya bila belum lewat ini sejak awal. */
const ENDING_BEFORE_MS = 3 * DAY_MS
const START_WITHIN_MS = 2 * DAY_MS
/** Batas penerima push "segera berakhir" per season (peringkat teratas dulu). */
const ENDING_MAX = 300

/** Peringkat season [$1, $2): XP terbanyak, seri = yang lebih dulu mencapainya, akun diblokir tidak ikut. Sama dengan aturan papan. */
const RANKED = `
  SELECT w.user_id, w.wxp, row_number() OVER (ORDER BY w.wxp DESC, w.last_at ASC, w.user_id ASC)::int AS rank
    FROM (
      SELECT e.user_id, sum(e.xp)::int AS wxp, max(e.created_at) AS last_at
        FROM xp_events e WHERE e.day >= $1::date AND e.day < $2::date GROUP BY e.user_id
    ) w JOIN users u ON u.id = w.user_id WHERE u.banned_at IS NULL`

const INSERT_SQL = `
INSERT INTO season_winners (season, season_start, rank, user_id, season_xp)
SELECT $3::int, $1::date, r.rank, r.user_id, r.wxp
  FROM (${RANKED}) r
 WHERE r.rank <= 3
ON CONFLICT DO NOTHING`

const PARTICIPANTS_SQL = `
INSERT INTO season_participants (season, user_id, rank, season_xp)
SELECT $3::int, r.user_id, r.rank, r.wxp
  FROM (${RANKED}) r
 WHERE r.rank <= 3 OR r.wxp >= ${MIN_PARTICIPANT_XP}
ON CONFLICT DO NOTHING`

/** Hadiah: frame juara dipasang otomatis bila pemenang belum memakai frame apa pun (yang sudah punya pilihan tidak ditimpa). */
const EQUIP_SQL = `
UPDATE users u SET frame = 'champ' || w.rank
  FROM season_winners w
 WHERE w.season = $1 AND w.user_id = u.id AND (u.frame IS NULL OR u.frame = '')`

/** Hadiah Coins juara season (Top 3): atomik & idempotent lewat indeks unik (user, kind, ref). */
const COIN_SQL = `
WITH w AS (
  SELECT w.user_id, CASE w.rank WHEN 1 THEN $2::bigint WHEN 2 THEN $3::bigint ELSE $4::bigint END AS amt
    FROM season_winners w WHERE w.season = $1::int
), l AS (
  SELECT u.id, u.coins, w.amt FROM users u JOIN w ON w.user_id = u.id FOR UPDATE OF u
), ins AS (
  INSERT INTO coin_transactions (user_id, delta, balance, kind, ref, note)
  SELECT id, amt, coins + amt, 'season', 'season:' || $1::text, 'Hadiah juara season ' || $1::text FROM l WHERE amt > 0
  ON CONFLICT DO NOTHING RETURNING user_id, delta
)
UPDATE users u SET coins = u.coins + ins.delta FROM ins WHERE u.id = ins.user_id`

/** Peringkat berjalan + selisih XP untuk melewati satu peringkat di atas (+1: seri dimenangkan yang lebih dulu). */
const ENDING_SQL = `
WITH r AS (${RANKED})
SELECT user_id, wxp, rank,
       CASE WHEN lag(wxp) OVER (ORDER BY rank) IS NULL THEN 0 ELSE lag(wxp) OVER (ORDER BY rank) - wxp + 1 END AS gap
  FROM r ORDER BY rank LIMIT ${ENDING_MAX}`

/**
 * Juara papan XP season. Tiap season baru (60 hari ≈ 2 bulan, 00.00 WIB) tiga teratas season sebelumnya dibekukan ke `season_winners`
 * (aturan urutan sama dengan papan: XP terbanyak, seri = yang lebih dulu mencapainya, akun diblokir tidak ikut), lalu tiap juara
 * dikirimi push sekali. Aman dipanggil berulang: baris yang sudah ada tidak dicatat ulang dan push yang sudah terkirim tidak diulang.
 */
export class SeasonChampions {
  private timer?: NodeJS.Timeout
  private first?: NodeJS.Timeout
  private running = false
  private doneSeason = 0

  constructor(
    private readonly pool: Pool,
    private readonly log: FastifyBaseLogger,
    private readonly push?: ChampionNotifier
  ) {}

  start(): void {
    if (this.timer) return
    this.first = setTimeout(() => void this.tick(), FIRST_TICK_MS)
    this.first.unref()
    this.timer = setInterval(() => void this.tick(), TICK_MS)
    this.timer.unref()
  }

  stop(): void {
    clearTimeout(this.first)
    clearInterval(this.timer)
    this.timer = undefined
  }

  private async tick(): Promise<void> {
    try {
      await this.finalize()
    } catch (e) {
      this.log.warn({ err: (e as Error).message }, 'season champions failed')
    }
  }

  async finalize(now = Date.now()): Promise<FinalizeResult> {
    if (this.running) return { season: 0, inserted: 0, notified: 0 }
    this.running = true
    try {
      const current = seasonWindow(now)
      const prev = current.season > 1 ? seasonWindow(current.startAt - 1) : undefined // 1 ms sebelum ganti season = season yang baru selesai
      let inserted = 0
      if (prev && this.doneSeason !== prev.season) {
        const res = await this.pool.query(INSERT_SQL, [prev.startDay, current.startDay, prev.season])
        inserted = res.rowCount ?? res.rows?.length ?? 0
        await this.pool.query(PARTICIPANTS_SQL, [prev.startDay, current.startDay, prev.season]) // lencana Veteran
        if (inserted) await this.pool.query(EQUIP_SQL, [prev.season]).catch(() => undefined) // hadiah frame juara
        const r = COIN_REWARDS.season
        await this.pool.query(COIN_SQL, [prev.season, r[1], r[2], r[3]]).catch(e => this.log.warn({ err: (e as Error).message }, 'season coins failed')) // hadiah Coins (aman diulang)
        this.doneSeason = prev.season
        if (inserted) this.log.info({ season: prev.season, inserted }, 'season champions recorded')
      }
      const notified = await this.notifyPending()
      await this.announce(now).catch(e => this.log.warn({ err: (e as Error).message }, 'season announce failed'))
      return { season: prev?.season ?? 0, inserted, notified }
    } finally {
      this.running = false
    }
  }

  /** Tandai pengumuman (season, kind) sebagai terkirim; true hanya untuk yang pertama (aman dari dobel kirim, juga lintas restart). */
  private async claim(season: number, kind: string): Promise<boolean> {
    const { rows } = await this.pool.query(
      'INSERT INTO season_notices (season, kind) VALUES ($1, $2) ON CONFLICT DO NOTHING RETURNING season',
      [season, kind]
    )
    return rows.length > 0
  }

  /** Push season: "season dimulai" (siaran) dan "segera berakhir" (personal, peringkat + selisih XP). Masing-masing sekali per season. */
  private async announce(now: number): Promise<void> {
    const push = this.push
    if (!push?.configured || (push.ready && !(await push.ready()))) return
    const cur = seasonWindow(now)

    if (push.seasonStart && now - cur.startAt < START_WITHIN_MS && (await this.claim(cur.season, 'start'))) {
      await push.seasonStart(cur.season).catch(e => this.log.warn({ err: (e as Error).message }, 'season start push failed'))
    }

    const left = cur.endAt - now
    if (push.seasonEnding && left > 0 && left <= ENDING_BEFORE_MS && (await this.claim(cur.season, 'ending'))) {
      const days = Math.max(1, Math.ceil(left / DAY_MS))
      const { rows } = await this.pool.query(ENDING_SQL, [cur.startDay, new Date(cur.endAt + 7 * 3600_000).toISOString().slice(0, 10)])
      for (const r of rows) {
        await push
          .seasonEnding(Number(r.user_id), cur.season, Number(r.rank), Number(r.gap), days)
          .catch(e => this.log.warn({ user: r.user_id, err: (e as Error).message }, 'season ending push failed'))
      }
      this.log.info({ season: cur.season, sent: rows.length }, 'season ending pushes sent')
    }
  }

  private async notifyPending(): Promise<number> {
    if (!this.push?.configured) return 0
    const { rows } = await this.pool.query(
      `SELECT season, rank, user_id, season_xp FROM season_winners
        WHERE notified_at IS NULL AND created_at > now() - interval '${RETRY_WINDOW}'
        ORDER BY season, rank`
    )
    let sent = 0
    for (const r of rows) {
      let ok = false
      try {
        ok = await this.push.champion(Number(r.user_id), Number(r.rank), Number(r.season_xp), Number(r.season))
      } catch (e) {
        this.log.warn({ user: r.user_id, err: (e as Error).message }, 'champion push failed')
      }
      if (!ok) continue // push dimatikan / gagal: coba lagi di putaran berikut (selama masih dalam jendela)
      sent++
      await this.pool
        .query('UPDATE season_winners SET notified_at = now() WHERE season = $1 AND rank = $2', [r.season, r.rank])
        .catch(() => undefined)
    }
    return sent
  }

  /** Riwayat juara satu pengguna (publik). */
  async history(userId: number): Promise<ChampionHistory> {
    const [counts, played, recent] = await Promise.all([
      this.pool.query('SELECT rank, count(*)::int AS n FROM season_winners WHERE user_id = $1 GROUP BY rank', [userId]),
      this.pool.query('SELECT count(*)::int AS n FROM season_participants WHERE user_id = $1', [userId]),
      this.pool.query(
        `SELECT season, to_char(season_start, 'YYYY-MM-DD') AS ws, rank, season_xp FROM season_winners WHERE user_id = $1 ORDER BY season DESC LIMIT 8`,
        [userId]
      )
    ])
    const n = (rank: number) => Number(counts.rows.find((r: { rank: unknown }) => Number(r.rank) === rank)?.n ?? 0)
    return {
      first: n(1),
      second: n(2),
      third: n(3),
      played: Number(played.rows[0]?.n ?? 0),
      recent: recent.rows.map((r: { season: unknown; ws: string; rank: unknown; season_xp: unknown }) => ({
        season: Number(r.season),
        weekStart: Date.parse(`${r.ws}T00:00:00+07:00`),
        rank: Number(r.rank),
        weekXp: Number(r.season_xp)
      }))
    }
  }
}
