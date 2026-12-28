import type { Pool } from 'pg'
import { inTx } from './coins.js'

export const MAX_SHIELDS = 2
export const FREE_SHIELDS = 3

const MONTH = `to_char(now() AT TIME ZONE 'Asia/Jakarta', 'YYYY-MM')`
export const freeLeftSql = `GREATEST(0, ${FREE_SHIELDS} - CASE WHEN streak_free_month = ${MONTH} THEN streak_free_used ELSE 0 END)`

export async function applyShields(pool: Pool, userId: number): Promise<void> {
  try {
    const has = await pool.query(`SELECT 1 FROM users WHERE id = $1::int AND streak_shields + ${freeLeftSql} > 0`, [userId])
    if (!has.rows[0]) return
    await inTx(pool, async c => {
      const u = await c.query(`SELECT streak_shields AS s, ${freeLeftSql} AS f FROM users WHERE id = $1::int FOR UPDATE`, [userId])
      const { rows } = await c.query(`SELECT (now() AT TIME ZONE 'Asia/Jakarta')::date - max(day) - 1 AS gap FROM read_days WHERE user_id = $1::int`, [userId])
      const gap = Number(rows[0]?.gap ?? 0)
      if (gap < 1 || gap > Number(u.rows[0]?.s ?? 0) + Number(u.rows[0]?.f ?? 0)) return
      await c.query(
        `INSERT INTO read_days (user_id, day) SELECT $1::int, (now() AT TIME ZONE 'Asia/Jakarta')::date - n FROM generate_series(1, $2::int) n ON CONFLICT DO NOTHING`,
        [userId, gap]
      )
      const free = Math.min(gap, Number(u.rows[0]?.f ?? 0))
      await c.query(
        `UPDATE users SET streak_free_used = ${FREE_SHIELDS} - ${freeLeftSql} + $2::int, streak_free_month = ${MONTH}, streak_shields = streak_shields - $3::int WHERE id = $1::int`,
        [userId, free, gap - free]
      )
    })
  } catch {
    return
  }
}
