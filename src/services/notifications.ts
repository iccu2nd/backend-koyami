import type { Pool } from 'pg'
import { originsFor, type CommentOrigin } from './origins.js'

interface NotificationItem {
  id: string
  kind: 'reply' | 'like' | 'friend' | 'profilelike'
  at: number
  unread: boolean
  target: string
  commentId: number
  parentId: number | null
  text: string
  actor: { id: number; username: string; displayName: string; avatarV: number }
  origin?: CommentOrigin
}

interface UnreadCount {
  count: number
  notif: number
  info: number
}

export type ReadKind = 'all' | 'notif' | 'info'

interface NotificationPage {
  seenAt: number
  infoSeenAt: number
  items: NotificationItem[]
}

const SNIPPET = 140
const snip = (s: unknown) => {
  const t = String(s ?? '').replace(/\s+/g, ' ').trim()
  return [...t].length > SNIPPET ? [...t].slice(0, SNIPPET).join('') + '…' : t
}

const REPLY_COND = `c.user_id <> $1 AND (c.reply_to_user_id = $1 OR EXISTS (SELECT 1 FROM comments p WHERE p.id = c.parent_id AND p.user_id = $1))`

export class NotificationService {
  constructor(private readonly pool: Pool) {}

  async list(userId: number, limit = 50): Promise<NotificationPage> {
    const { rows } = await this.pool.query(
      `SELECT x.*, (SELECT notif_seen_at FROM users WHERE id = $1) AS seen, (SELECT info_seen_at FROM users WHERE id = $1) AS info_seen FROM (
         SELECT 'reply' AS kind, 'r' || c.id AS id, c.created_at AS at, c.target, COALESCE(NULLIF(c.body, ''), '[stiker]') AS text, c.id AS cid, c.parent_id AS pid,
                u.id AS uid, u.username, u.display_name, CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END AS avatar_v
           FROM comments c JOIN users u ON u.id = c.user_id
          WHERE ${REPLY_COND}
         UNION ALL
         SELECT 'like', 'l' || v.comment_id || ':' || v.user_id, v.created_at, cm.target, COALESCE(NULLIF(cm.body, ''), '[stiker]'), cm.id, cm.parent_id,
                u.id, u.username, u.display_name, CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END
           FROM comment_votes v JOIN comments cm ON cm.id = v.comment_id JOIN users u ON u.id = v.user_id
          WHERE cm.user_id = $1 AND v.user_id <> $1 AND v.value = 1 AND v.created_at IS NOT NULL
         UNION ALL
         SELECT 'friend', 'f' || fr.requester, fr.created_at, '', '', 0, NULL::bigint,
                u.id, u.username, u.display_name, CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END
           FROM friendships fr JOIN users u ON u.id = fr.requester
          WHERE NOT fr.accepted AND fr.requester <> $1 AND (fr.user_a = $1 OR fr.user_b = $1)
         UNION ALL
         SELECT 'profilelike', 'p' || pl.liker_id, pl.created_at, '', '', 0, NULL::bigint,
                u.id, u.username, u.display_name, CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END
           FROM profile_likes pl JOIN users u ON u.id = pl.liker_id
          WHERE pl.user_id = $1
       ) x ORDER BY x.at DESC LIMIT $2`,
      [userId, limit]
    )
    let seen = 0
    let infoSeen = 0
    if (rows.length) {
      seen = new Date(rows[0].seen).getTime()
      infoSeen = new Date(rows[0].info_seen).getTime()
    } else {
      const r = await this.pool.query('SELECT notif_seen_at, info_seen_at FROM users WHERE id = $1', [userId])
      seen = r.rows[0] ? new Date(r.rows[0].notif_seen_at).getTime() : 0
      infoSeen = r.rows[0] ? new Date(r.rows[0].info_seen_at).getTime() : 0
    }
    const origins = await originsFor(this.pool, rows.filter(r => r.kind !== 'friend' && r.kind !== 'profilelike').map(r => String(r.target)))
    return {
      seenAt: seen,
      infoSeenAt: infoSeen,
      items: rows.map(r => {
        const at = new Date(r.at).getTime()
        return {
          id: String(r.id),
          kind: r.kind === 'like' || r.kind === 'friend' || r.kind === 'profilelike' ? r.kind : 'reply',
          at,
          unread: r.kind === 'friend' || at > seen,
          target: String(r.target),
          commentId: Number(r.cid),
          parentId: r.pid == null ? null : Number(r.pid),
          text: snip(r.text),
          actor: { id: Number(r.uid), username: r.username, displayName: r.display_name ?? '', avatarV: Number(r.avatar_v ?? 0) },
          origin: r.kind === 'friend' || r.kind === 'profilelike' ? undefined : origins.get(String(r.target))
        } as NotificationItem
      })
    }
  }

  async unreadCount(userId: number): Promise<UnreadCount> {
    const { rows } = await this.pool.query(
      `SELECT (
         -- Dipecah jadi dua jalur (bukan OR EXISTS) supaya masing-masing memakai index; UNION membuang yang terhitung dobel.
         (SELECT count(*) FROM (
            SELECT c.id FROM comments c
             WHERE c.reply_to_user_id = u.id AND c.user_id <> u.id AND c.created_at > u.notif_seen_at
            UNION
            SELECT c.id FROM comments p JOIN comments c ON c.parent_id = p.id
             WHERE p.user_id = u.id AND c.user_id <> u.id AND c.created_at > u.notif_seen_at
          ) replies)
       + (SELECT count(*) FROM comment_votes v JOIN comments cm ON cm.id = v.comment_id
           WHERE v.created_at > u.notif_seen_at AND v.value = 1 AND v.user_id <> u.id AND cm.user_id = u.id)
       + (SELECT count(*) FROM friendships fr WHERE NOT fr.accepted AND fr.requester <> u.id AND (fr.user_a = u.id OR fr.user_b = u.id))
       + (SELECT count(*) FROM profile_likes pl WHERE pl.user_id = u.id AND pl.created_at > u.notif_seen_at)
       )::int AS notif,
       (SELECT count(*) FROM announcements a WHERE a.active AND (a.expires_at IS NULL OR a.expires_at > now()) AND a.created_at > u.info_seen_at)::int AS info
       FROM users u WHERE u.id = $1`,
      [userId]
    )
    const notif = Number(rows[0]?.notif ?? 0)
    const info = Number(rows[0]?.info ?? 0)
    return { count: notif + info, notif, info }
  }

  async markRead(userId: number, kind: ReadKind = 'all'): Promise<void> {
    const sets = [kind !== 'info' ? 'notif_seen_at = now()' : '', kind !== 'notif' ? 'info_seen_at = now()' : ''].filter(Boolean).join(', ')
    await this.pool.query(`UPDATE users SET ${sets} WHERE id = $1`, [userId])
  }
}
