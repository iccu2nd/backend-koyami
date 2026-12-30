import type { Pool } from 'pg'
import { AppError, NotFoundError, ValidationError } from '../core/errors.js'
import type { Hub } from './hub.js'
import { cleanEmoji } from '../core/emoji.js'

const USER_REPORT_REASONS = new Set(['spam', 'harassment', 'inappropriate', 'impersonation', 'other'])

export type FriendStatus = 'self' | 'none' | 'incoming' | 'outgoing' | 'friends'
export interface FriendState { status: FriendStatus; count: number }
export interface FriendRequestNotifier {
  friendRequest(userId: number, fromId: number, fromName: string): Promise<boolean>
  directMessage?(userId: number, fromId: number, fromName: string, body: string, msgId: number): Promise<boolean>
}

export function directPreview(body: string, sticker: string | null): string {
  if (body.startsWith('koyami://komik?')) return 'Membagikan sebuah komik'
  return body.trim() || (sticker ? 'Stiker' : '')
}
export interface Friend {
  id: number; username: string; displayName: string; avatarV: number; unread?: number
  lastId?: number; lastBody?: string; lastSticker?: string | null; lastMine?: boolean; lastRead?: boolean; lastAt?: number
  online?: boolean; lastSeen?: number
  seenHidden?: boolean
}
export interface DirectReplyRef { id: number; mine: boolean; body: string; sticker: string | null }
export interface DirectMessage { id: number; mine: boolean; body: string; at: number; read: boolean; sticker: string | null; replyTo: DirectReplyRef | null; reactions: DirectReaction[] }
export interface DirectReaction { emoji: string; count: number; mine: boolean }

/** `{userId: emoji}` dari database -> daftar chip dari sudut pandang [viewer]. */
function toReactions(raw: unknown, viewer: number): DirectReaction[] {
  const out = new Map<string, DirectReaction>()
  for (const [userId, emoji] of Object.entries((raw ?? {}) as Record<string, string>)) {
    const r = out.get(emoji) ?? { emoji, count: 0, mine: false }
    r.count++
    if (Number(userId) === viewer) r.mine = true
    out.set(emoji, r)
  }
  return [...out.values()]
}

const pair = (a: number, b: number) => (a < b ? [a, b] : [b, a])
const toFriend = (r: Record<string, unknown>, me = 0): Friend => {
  const f: Friend = { id: Number(r.id), username: String(r.username), displayName: String(r.display_name ?? ''), avatarV: Number(r.avatar_v ?? 0), unread: Number(r.unread ?? 0) }
  if (r.last_id != null) {
    f.lastId = Number(r.last_id)
    f.lastBody = String(r.last_body ?? '')
    f.lastSticker = r.last_sticker ? String(r.last_sticker) : null
    f.lastMine = Number(r.last_sender) === me
    f.lastRead = r.last_read === true
    f.lastAt = new Date(r.last_at as string).getTime()
  }
  return f
}

const LIST_TTL_MS = 3_000
const LIST_CACHE_MAX = 2_000

export class FriendService {
  private readonly listCache = new Map<number, { at: number; rows: any[] }>()
  private readonly listPending = new Map<number, Promise<any[]>>()

  constructor(private readonly pool: Pool, private readonly push?: FriendRequestNotifier, private readonly hub?: Hub) {}

  private dirty(...ids: number[]) {
    for (const id of ids) {
      this.listCache.delete(id)
      this.listPending.delete(id)
    }
  }

  private cachedRows(me: number, load: () => Promise<any[]>): Promise<any[]> {
    const hit = this.listCache.get(me)
    if (hit && Date.now() - hit.at < LIST_TTL_MS) return Promise.resolve(hit.rows)
    const live = this.listPending.get(me)
    if (live) return live
    const p: Promise<any[]> = load()
      .then(rows => {
        if (this.listPending.get(me) === p) {
          this.listCache.set(me, { at: Date.now(), rows })
          if (this.listCache.size > LIST_CACHE_MAX) this.listCache.delete(this.listCache.keys().next().value as number)
        }
        return rows
      })
      .finally(() => {
        if (this.listPending.get(me) === p) this.listPending.delete(me)
      })
    this.listPending.set(me, p)
    return p
  }

  async state(me: number, other: number): Promise<FriendState> {
    const [rel, total] = await Promise.all([
      this.pool.query('SELECT requester, accepted FROM friendships WHERE user_a = $1 AND user_b = $2', pair(me, other)),
      this.pool.query('SELECT count(*)::int AS n FROM friendships WHERE accepted AND (user_a = $1 OR user_b = $1)', [other])
    ])
    const r = rel.rows[0]
    const status: FriendStatus = me === other ? 'self' : !r ? 'none' : r.accepted ? 'friends' : Number(r.requester) === me ? 'outgoing' : 'incoming'
    return { status, count: Number(total.rows[0]?.n ?? 0) }
  }

  async blocks(me: number): Promise<number[]> {
    const { rows } = await this.pool.query('SELECT blocked_id FROM user_blocks WHERE blocker_id = $1', [me])
    return rows.map(r => Number(r.blocked_id))
  }

  /** Blokir = pertemanan & permintaan dihapus, jadi pesan ikut tertahan (kirim pesan wajib berteman). */
  async block(me: number, other: number): Promise<void> {
    if (me === other) throw new ValidationError('Tidak bisa memblokir diri sendiri')
    const found = await this.pool.query('SELECT 1 FROM users WHERE id = $1', [other])
    if (!found.rowCount) throw new NotFoundError('Pengguna tidak ditemukan')
    await this.pool.query('INSERT INTO user_blocks (blocker_id, blocked_id) VALUES ($1, $2) ON CONFLICT DO NOTHING', [me, other])
    await this.remove(me, other)
  }

  async unblock(me: number, other: number): Promise<void> {
    await this.pool.query('DELETE FROM user_blocks WHERE blocker_id = $1 AND blocked_id = $2', [me, other])
  }

  async add(me: number, other: number): Promise<FriendState> {
    if (me === other) throw new ValidationError('Tidak bisa berteman dengan diri sendiri')
    const found = await this.pool.query('SELECT username, display_name FROM users WHERE id = $1', [other])
    if (!found.rows[0]) throw new NotFoundError('Pengguna tidak ditemukan')
    const blocked = await this.pool.query('SELECT 1 FROM user_blocks WHERE (blocker_id = $1 AND blocked_id = $2) OR (blocker_id = $2 AND blocked_id = $1)', [me, other])
    if (blocked.rows.length) throw new ValidationError('Tidak bisa mengirim permintaan teman ke pengguna ini')
    const [a, b] = pair(me, other)
    const ins = await this.pool.query('INSERT INTO friendships (user_a, user_b, requester) VALUES ($1, $2, $3) ON CONFLICT (user_a, user_b) DO NOTHING RETURNING 1', [a, b, me])
    if (ins.rows[0]) this.notifyRequest(me, other)
    else await this.pool.query('UPDATE friendships SET accepted = true WHERE user_a = $1 AND user_b = $2 AND requester <> $3 AND NOT accepted', [a, b, me])
    this.dirty(me, other)
    return this.state(me, other)
  }

  private notifyRequest(from: number, to: number): void {
    if (!this.push) return
    void (async () => {
      const { rows } = await this.pool.query('SELECT username, display_name FROM users WHERE id = $1', [from])
      const u = rows[0]
      if (!u) return
      await this.push!.friendRequest(to, from, String(u.display_name || u.username))
    })().catch(() => {})
  }

  private notifyMessage(from: number, to: number, preview: string, msgId: number): void {
    const push = this.push
    if (!push?.directMessage) return
    void (async () => {
      const { rows } = await this.pool.query('SELECT username, display_name FROM users WHERE id = $1', [from])
      const u = rows[0]
      if (!u) return
      await push.directMessage!(to, from, String(u.display_name || u.username), preview, msgId)
    })().catch(() => {})
  }

  async reportUser(me: number, other: number, reason: unknown): Promise<void> {
    if (me === other) throw new ValidationError('Tidak bisa melaporkan diri sendiri')
    const found = await this.pool.query('SELECT 1 FROM users WHERE id = $1', [other])
    if (!found.rowCount) throw new NotFoundError('Pengguna tidak ditemukan')
    const code = typeof reason === 'string' && USER_REPORT_REASONS.has(reason) ? reason : 'other'
    await this.pool.query(
      'INSERT INTO user_reports (reported_id, reporter_id, reason) VALUES ($1, $2, $3) ON CONFLICT (reported_id, reporter_id) DO UPDATE SET reason = EXCLUDED.reason, created_at = now()',
      [other, me, code]
    )
  }

  async markRead(me: number, other: number, upTo: number): Promise<void> {
    if (!Number.isSafeInteger(upTo) || upTo <= 0 || !Number.isSafeInteger(other) || other <= 0) return
    try {
      const { rows } = await this.pool.query('UPDATE direct_messages SET read = true WHERE receiver = $1 AND sender = $2 AND NOT read AND id <= $3 RETURNING id', [me, other, upTo])
      if (rows.length) {
        this.dirty(me, other)
        this.hub?.emit(other, { t: 'read', from: me, upTo: rows.reduce((m, r) => Math.max(m, Number(r.id)), 0) })
      }
    } catch {
    }
  }

  async presenceChanged(userId: number, online: boolean): Promise<void> {
    try {
      if (!online) await this.pool.query('UPDATE users SET last_seen_at = now() WHERE id = $1', [userId])
      const { rows } = await this.pool.query('SELECT f.friend FROM (SELECT CASE WHEN user_a = $1 THEN user_b ELSE user_a END AS friend FROM friendships WHERE accepted AND (user_a = $1 OR user_b = $1) LIMIT 500) f WHERE NOT EXISTS (SELECT 1 FROM users u WHERE u.id IN ($1, f.friend) AND u.last_seen_hidden)', [userId])
      for (const r of rows) this.hub?.emit(Number(r.friend), { t: 'presence', from: userId, online })
    } catch {
    }
  }

  async remove(me: number, other: number): Promise<FriendState> {
    await this.pool.query('DELETE FROM friendships WHERE user_a = $1 AND user_b = $2', pair(me, other))
    this.dirty(me, other)
    return this.state(me, other)
  }

  async list(me: number): Promise<{ friends: Friend[]; incoming: Friend[]; outgoing: Friend[] }> {
    const rows = await this.cachedRows(me, () => this.pool.query(
      `SELECT u.id, u.username, u.display_name, CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END AS avatar_v, f.accepted, f.requester,
              (SELECT count(*)::int FROM direct_messages d WHERE d.receiver = $1 AND d.sender = u.id AND NOT d.read) AS unread,
              lm.id AS last_id, lm.sender AS last_sender, lm.body AS last_body, lm.sticker_url AS last_sticker, lm.read AS last_read, lm.created_at AS last_at, u.last_seen_at, u.last_seen_hidden AS seen_hidden,
              (SELECT me.last_seen_hidden FROM users me WHERE me.id = $1) AS me_hidden
         FROM friendships f JOIN users u ON u.id = CASE WHEN f.user_a = $1 THEN f.user_b ELSE f.user_a END
         LEFT JOIN LATERAL (
           SELECT d.id, d.sender, d.body, d.sticker_url, d.read, d.created_at FROM direct_messages d
            WHERE f.accepted AND LEAST(d.sender, d.receiver) = LEAST($1::int, u.id) AND GREATEST(d.sender, d.receiver) = GREATEST($1::int, u.id)
            ORDER BY d.id DESC LIMIT 1
         ) lm ON true
        WHERE f.user_a = $1 OR f.user_b = $1
        ORDER BY f.created_at DESC LIMIT 500`,
      [me]
    ).then((r: { rows: any[] }) => r.rows))
    return {
      friends: rows.filter(r => r.accepted).map(r => {
        const f = toFriend(r, me)
        f.seenHidden = r.seen_hidden === true || r.me_hidden === true
        f.online = !f.seenHidden && (this.hub?.isOnline(f.id) ?? false)
        f.lastSeen = f.seenHidden ? 0 : f.online ? Date.now() : r.last_seen_at ? new Date(r.last_seen_at as string).getTime() : 0
        return f
      }),
      incoming: rows.filter(r => !r.accepted && Number(r.requester) !== me).map(r => toFriend(r)),
      outgoing: rows.filter(r => !r.accepted && Number(r.requester) === me).map(r => toFriend(r))
    }
  }

  private async requireFriend(me: number, other: number): Promise<void> {
    const { rows } = await this.pool.query('SELECT 1 FROM friendships WHERE user_a = $1 AND user_b = $2 AND accepted', pair(me, other))
    if (!rows[0]) throw new AppError(403, 'NOT_FRIENDS', 'Chat hanya untuk sesama teman')
  }

  async messages(me: number, other: number, after = 0, before = 0): Promise<DirectMessage[]> {
    await this.requireFriend(me, other)
    const { rows } = await this.pool.query(
      `SELECT id, sender, body, created_at, read, sticker_url, reply_to, reply_sender, reply_body, reply_sticker, reactions FROM direct_messages
        WHERE LEAST(sender, receiver) = $1 AND GREATEST(sender, receiver) = $2 AND id > $3 AND ($4::bigint = 0 OR id < $4)
        ORDER BY id ${after > 0 ? 'ASC' : 'DESC'} LIMIT 50`,
      [...pair(me, other), after, before]
    )
    const last = rows.reduce((m, r) => Math.max(m, Number(r.id)), 0)
    if (last) {
      const up = await this.pool.query('UPDATE direct_messages SET read = true WHERE receiver = $1 AND sender = $2 AND NOT read AND id <= $3', [me, other, last])
      if (up.rowCount) {
        this.dirty(me, other)
        this.hub?.emit(other, { t: 'read', from: me, upTo: last })
      }
    }
    const list = rows.map((r: Record<string, unknown>): DirectMessage => ({
      id: Number(r.id), mine: Number(r.sender) === me, body: String(r.body), at: new Date(r.created_at as string).getTime(), read: r.read === true, sticker: r.sticker_url ? String(r.sticker_url) : null,
      replyTo: r.reply_to != null ? { id: Number(r.reply_to), mine: Number(r.reply_sender) === me, body: String(r.reply_body ?? ''), sticker: r.reply_sticker ? String(r.reply_sticker) : null } : null,
      reactions: toReactions(r.reactions, me)
    }))
    return after > 0 ? list : list.reverse()
  }

  async send(me: number, other: number, body: unknown, stickerId?: number | null, replyToId?: number | null): Promise<DirectMessage> {
    const text = typeof body === 'string' ? body.trim() : ''
    if (text.length > 500) throw new ValidationError('Pesan maksimal 500 karakter')
    let sticker: string | null = null
    if (stickerId != null) {
      const { rows: sr } = await this.pool.query('SELECT url FROM stickers WHERE id = $1', [stickerId])
      if (!sr[0]) throw new ValidationError('Stiker tidak ditemukan')
      sticker = String(sr[0].url)
    }
    if (!text && !sticker) throw new ValidationError('Pesan 1–500 karakter')
    await this.requireFriend(me, other)
    let reply: { id: number; sender: number; body: string; sticker: string | null } | null = null
    if (replyToId != null) {
      const q = await this.pool.query(
        'SELECT id, sender, body, sticker_url FROM direct_messages WHERE id = $1 AND LEAST(sender, receiver) = $2 AND GREATEST(sender, receiver) = $3',
        [replyToId, ...pair(me, other)]
      )
      if (!q.rows[0]) throw new NotFoundError('Pesan yang dibalas sudah tidak ada')
      reply = { id: Number(q.rows[0].id), sender: Number(q.rows[0].sender), body: String(q.rows[0].body), sticker: q.rows[0].sticker_url ? String(q.rows[0].sticker_url) : null }
    }
    const { rows } = await this.pool.query(
      'INSERT INTO direct_messages (sender, receiver, body, sticker_url, reply_to, reply_sender, reply_body, reply_sticker) VALUES ($1, $2, $3, $4, $5, $6, $7, $8) RETURNING id, created_at',
      [me, other, text, sticker, reply?.id ?? null, reply?.sender ?? null, reply?.body ?? null, reply?.sticker ?? null]
    )
    const at = new Date(rows[0].created_at as string).getTime()
    this.dirty(me, other)
    this.hub?.emit(other, {
      t: 'dm', from: me, id: Number(rows[0].id),
      msg: { id: Number(rows[0].id), mine: false, body: text, at, read: false, sticker, reactions: [], replyTo: reply ? { id: reply.id, mine: reply.sender === other, body: reply.body, sticker: reply.sticker } : null }
    })
    this.notifyMessage(me, other, directPreview(text, sticker), Number(rows[0].id))
    return {
      id: Number(rows[0].id), mine: true, body: text, at, read: false, sticker, reactions: [],
      replyTo: reply ? { id: reply.id, mine: reply.sender === me, body: reply.body, sticker: reply.sticker } : null
    }
  }

  /** Satu reaksi per orang per pesan; emoji kosong = cabut. Satu UPDATE atomik, jadi dua reaksi bersamaan tidak saling menimpa. */
  async react(me: number, other: number, id: number, emoji: unknown): Promise<DirectReaction[]> {
    const e = cleanEmoji(emoji)
    await this.requireFriend(me, other)
    const { rows } = await this.pool.query(
      `UPDATE direct_messages
          SET reactions = CASE WHEN $2::text = '' THEN reactions - $3::text ELSE jsonb_set(reactions, ARRAY[$3::text], to_jsonb($2::text)) END
        WHERE id = $1 AND LEAST(sender, receiver) = $4 AND GREATEST(sender, receiver) = $5
        RETURNING reactions`,
      [id, e, String(me), ...pair(me, other)]
    )
    if (!rows[0]) throw new NotFoundError('Pesan tidak ditemukan')
    this.hub?.emit(other, { t: 'react', from: me, id, reactions: toReactions(rows[0].reactions, other) })
    return toReactions(rows[0].reactions, me)
  }

  async removeMessage(me: number, other: number, id: number): Promise<void> {
    const r = await this.pool.query('DELETE FROM direct_messages WHERE id = $1 AND sender = $2 AND receiver = $3', [id, me, other])
    if (!r.rowCount) throw new NotFoundError('Pesan tidak ditemukan')
    this.dirty(me, other)
    this.hub?.emit(other, { t: 'del', from: me, id })
  }

  async readUpTo(me: number, other: number): Promise<number> {
    await this.requireFriend(me, other)
    const { rows } = await this.pool.query('SELECT COALESCE(max(id), 0)::bigint AS n FROM direct_messages WHERE sender = $1 AND receiver = $2 AND read', [me, other])
    return Number(rows[0]?.n ?? 0)
  }
}
