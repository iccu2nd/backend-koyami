import type { Pool } from 'pg'
import { AppError, NotFoundError, ValidationError } from '../core/errors.js'

export type FriendStatus = 'self' | 'none' | 'incoming' | 'outgoing' | 'friends'
export interface FriendState { status: FriendStatus; count: number }
export interface Friend { id: number; username: string; displayName: string; avatarV: number; unread?: number }
export interface DirectMessage { id: number; mine: boolean; body: string; at: number }

const pair = (a: number, b: number) => (a < b ? [a, b] : [b, a])
const toFriend = (r: Record<string, unknown>): Friend => ({ id: Number(r.id), username: String(r.username), displayName: String(r.display_name ?? ''), avatarV: Number(r.avatar_v ?? 0), unread: Number(r.unread ?? 0) })

export class FriendService {
  constructor(private readonly pool: Pool) {}

  async state(me: number, other: number): Promise<FriendState> {
    const [rel, total] = await Promise.all([
      this.pool.query('SELECT requester, accepted FROM friendships WHERE user_a = $1 AND user_b = $2', pair(me, other)),
      this.pool.query('SELECT count(*)::int AS n FROM friendships WHERE accepted AND (user_a = $1 OR user_b = $1)', [other])
    ])
    const r = rel.rows[0]
    const status: FriendStatus = me === other ? 'self' : !r ? 'none' : r.accepted ? 'friends' : Number(r.requester) === me ? 'outgoing' : 'incoming'
    return { status, count: Number(total.rows[0]?.n ?? 0) }
  }

  async add(me: number, other: number): Promise<FriendState> {
    if (me === other) throw new ValidationError('Tidak bisa berteman dengan diri sendiri')
    const found = await this.pool.query('SELECT 1 FROM users WHERE id = $1', [other])
    if (!found.rows[0]) throw new NotFoundError('Pengguna tidak ditemukan')
    await this.pool.query(
      `INSERT INTO friendships (user_a, user_b, requester) VALUES ($1, $2, $3)
       ON CONFLICT (user_a, user_b) DO UPDATE SET accepted = true WHERE friendships.requester <> EXCLUDED.requester`,
      [...pair(me, other), me]
    )
    return this.state(me, other)
  }

  async remove(me: number, other: number): Promise<FriendState> {
    await this.pool.query('DELETE FROM friendships WHERE user_a = $1 AND user_b = $2', pair(me, other))
    return this.state(me, other)
  }

  async list(me: number): Promise<{ friends: Friend[]; incoming: Friend[] }> {
    const { rows } = await this.pool.query(
      `SELECT u.id, u.username, u.display_name, CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END AS avatar_v, f.accepted,
              (SELECT count(*)::int FROM direct_messages d WHERE d.receiver = $1 AND d.sender = u.id AND NOT d.read) AS unread
         FROM friendships f JOIN users u ON u.id = CASE WHEN f.user_a = $1 THEN f.user_b ELSE f.user_a END
        WHERE (f.user_a = $1 OR f.user_b = $1) AND (f.accepted OR f.requester <> $1)
        ORDER BY f.created_at DESC LIMIT 500`,
      [me]
    )
    return { friends: rows.filter(r => r.accepted).map(toFriend), incoming: rows.filter(r => !r.accepted).map(toFriend) }
  }

  private async requireFriend(me: number, other: number): Promise<void> {
    const { rows } = await this.pool.query('SELECT 1 FROM friendships WHERE user_a = $1 AND user_b = $2 AND accepted', pair(me, other))
    if (!rows[0]) throw new AppError(403, 'NOT_FRIENDS', 'Chat hanya untuk sesama teman')
  }

  async messages(me: number, other: number, after = 0, before = 0): Promise<DirectMessage[]> {
    await this.requireFriend(me, other)
    const { rows } = await this.pool.query(
      `SELECT id, sender, body, created_at FROM direct_messages
        WHERE LEAST(sender, receiver) = $1 AND GREATEST(sender, receiver) = $2 AND id > $3 AND ($4::bigint = 0 OR id < $4)
        ORDER BY id ${after > 0 ? 'ASC' : 'DESC'} LIMIT 50`,
      [...pair(me, other), after, before]
    )
    const last = rows.reduce((m, r) => Math.max(m, Number(r.id)), 0)
    if (last) await this.pool.query('UPDATE direct_messages SET read = true WHERE receiver = $1 AND sender = $2 AND NOT read AND id <= $3', [me, other, last])
    const list = rows.map((r: Record<string, unknown>) => ({ id: Number(r.id), mine: Number(r.sender) === me, body: String(r.body), at: new Date(r.created_at as string).getTime() }))
    return after > 0 ? list : list.reverse()
  }

  async send(me: number, other: number, body: unknown): Promise<DirectMessage> {
    const text = typeof body === 'string' ? body.trim() : ''
    if (!text || text.length > 500) throw new ValidationError('Pesan 1–500 karakter')
    await this.requireFriend(me, other)
    const { rows } = await this.pool.query('INSERT INTO direct_messages (sender, receiver, body) VALUES ($1, $2, $3) RETURNING id, created_at', [me, other, text])
    return { id: Number(rows[0].id), mine: true, body: text, at: new Date(rows[0].created_at as string).getTime() }
  }
}
