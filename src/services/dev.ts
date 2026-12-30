import type { Pool } from 'pg'

/** Akun dev (email di DEV_EMAILS) tidak ikut leaderboard dan juara season. XP, level, dan Coins tidak diubah. */
export async function syncDevAccounts(pool: Pool, emails: readonly string[]): Promise<void> {
  await pool.query(`UPDATE users SET is_dev = (lower(COALESCE(email, '')) = ANY($1::text[])) WHERE is_dev IS DISTINCT FROM (lower(COALESCE(email, '')) = ANY($1::text[]))`, [emails])
}
