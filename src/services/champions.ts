import type { FastifyBaseLogger } from 'fastify'
import type { Pool } from 'pg'
import { seasonWindow } from '../core/xp.js'

/** Pengirim push juara (diimplementasi PushService). Mengembalikan true bila benar-benar terkirim. */
export interface ChampionNotifier {
  readonly configured: boolean
  champion(userId: number, rank: number, seasonXp: number, season: number): Promise<boolean>
}

export interface ChampionHistory {
  /** jumlah season menjadi juara 1 / 2 / 3 */
  first: number
  second: number
  third: number
  /** juara terbaru dulu (maks. 8): `weekStart` = awal season itu, 00.00 WIB (epoch ms); `weekXp` = XP season (nama `week*` demi kompatibilitas app lama) */
  recent: { season: number; weekStart: number; rank: number; weekXp: number }[]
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

const INSERT_SQL = `
INSERT INTO season_winners (season, season_start, rank, user_id, season_xp)
SELECT $3::int, $1::date, r.rank, r.user_id, r.wxp
  FROM (
    SELECT w.user_id, w.wxp, row_number() OVER (ORDER BY w.wxp DESC, w.last_at ASC, w.user_id ASC)::int AS rank
      FROM (
        SELECT e.user_id, sum(e.xp)::int AS wxp, max(e.created_at) AS last_at
          FROM xp_events e WHERE e.day >= $1::date AND e.day < $2::date GROUP BY e.user_id
      ) w JOIN users u ON u.id = w.user_id WHERE u.banned_at IS NULL
  ) r
 WHERE r.rank <= 3
ON CONFLICT DO NOTHING`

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
        this.doneSeason = prev.season
        if (inserted) this.log.info({ season: prev.season, inserted }, 'season champions recorded')
      }
      const notified = await this.notifyPending()
      return { season: prev?.season ?? 0, inserted, notified }
    } finally {
      this.running = false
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
    const [counts, recent] = await Promise.all([
      this.pool.query('SELECT rank, count(*)::int AS n FROM season_winners WHERE user_id = $1 GROUP BY rank', [userId]),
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
      recent: recent.rows.map((r: { season: unknown; ws: string; rank: unknown; season_xp: unknown }) => ({
        season: Number(r.season),
        weekStart: Date.parse(`${r.ws}T00:00:00+07:00`),
        rank: Number(r.rank),
        weekXp: Number(r.season_xp)
      }))
    }
  }
}
