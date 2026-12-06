import type { Pool } from 'pg'
import { originsFor, type CommentOrigin } from './origins.js'

interface NotificationItem {
  /** unik per kejadian: `r<id balasan>`, `l<id komentar>:<id penyuka>` atau `f<id pengirim>` (permintaan teman yang belum dijawab) */
  id: string
  kind: 'reply' | 'like' | 'friend'
  /** epoch ms */
  at: number
  /** lebih baru dari `seenAt` */
  unread: boolean
  /** `s:<id seri>` / `c:<id chapter>` — tempat komentarnya berada; kosong untuk kind `friend` */
  target: string
  /** komentar yang dituju: reply = balasan barunya; like = komentar kita yang disukai */
  commentId: number
  /** id komentar teratas bila `commentId` itu sebuah balasan; null bila komentar teratas */
  parentId: number | null
  /** reply: isi balasan; like: isi komentar kita yang disukai (dipotong) */
  text: string
  actor: { id: number; username: string; displayName: string; avatarV: number }
  /** judul/cover seri (+ chapter) tempat komentar berada; kosong bila belum ada di DB lokal */
  origin?: CommentOrigin
}

interface UnreadCount {
  /** notif + info */
  count: number
  /** balasan + like yang belum dibaca + permintaan teman yang belum dijawab */
  notif: number
  /** pengumuman aktif yang belum dibaca */
  info: number
}

export type ReadKind = 'all' | 'notif' | 'info'

interface NotificationPage {
  /** epoch ms terakhir tab Aktivitas dibuka (balasan & like) */
  seenAt: number
  /** epoch ms terakhir tab Informasi dibuka (dipakai app untuk menandai pengumuman yang belum dibaca) */
  infoSeenAt: number
  items: NotificationItem[]
}

const SNIPPET = 140
const snip = (s: unknown) => {
  const t = String(s ?? '').replace(/\s+/g, ' ').trim()
  return [...t].length > SNIPPET ? [...t].slice(0, SNIPPET).join('') + '…' : t
}

/** Balasan terhadap komentar kita (balasan di komentar teratas kita, atau balasan yang menyebut kita). */
const REPLY_COND = `c.user_id <> $1 AND (c.reply_to_user_id = $1 OR EXISTS (SELECT 1 FROM comments p WHERE p.id = c.parent_id AND p.user_id = $1))`

/** Notifikasi akun: balasan & like pada komentar kita. Pengumuman admin (tab Informasi) datang dari AnnouncementRepo. */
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
    const origins = await originsFor(this.pool, rows.filter(r => r.kind !== 'friend').map(r => String(r.target)))
    return {
      seenAt: seen,
      infoSeenAt: infoSeen,
      items: rows.map(r => {
        const at = new Date(r.at).getTime()
        return {
          id: String(r.id),
          kind: r.kind === 'like' ? 'like' : r.kind === 'friend' ? 'friend' : 'reply',
          at,
          unread: r.kind === 'friend' || at > seen,
          target: String(r.target),
          commentId: Number(r.cid),
          parentId: r.pid == null ? null : Number(r.pid),
          text: snip(r.text),
          actor: { id: Number(r.uid), username: r.username, displayName: r.display_name ?? '', avatarV: Number(r.avatar_v ?? 0) },
          origin: r.kind === 'friend' ? undefined : origins.get(String(r.target))
        } as NotificationItem
      })
    }
  }

  /** Jumlah belum dibaca: balasan + like + permintaan teman yang belum dijawab (tetap menyala sampai diterima / ditolak) dan pengumuman aktif (sejak `info_seen_at`). */
  async unreadCount(userId: number): Promise<UnreadCount> {
    const { rows } = await this.pool.query(
      `SELECT (
         (SELECT count(*) FROM comments c WHERE c.created_at > u.notif_seen_at AND ${REPLY_COND.replace(/\$1/g, 'u.id')})
       + (SELECT count(*) FROM comment_votes v JOIN comments cm ON cm.id = v.comment_id
           WHERE v.created_at > u.notif_seen_at AND v.value = 1 AND v.user_id <> u.id AND cm.user_id = u.id)
       + (SELECT count(*) FROM friendships fr WHERE NOT fr.accepted AND fr.requester <> u.id AND (fr.user_a = u.id OR fr.user_b = u.id))
       )::int AS notif,
       (SELECT count(*) FROM announcements a WHERE a.active AND (a.expires_at IS NULL OR a.expires_at > now()) AND a.created_at > u.info_seen_at)::int AS info
       FROM users u WHERE u.id = $1`,
      [userId]
    )
    const notif = Number(rows[0]?.notif ?? 0)
    const info = Number(rows[0]?.info ?? 0)
    return { count: notif + info, notif, info }
  }

  /** `notif` = tab Aktivitas, `info` = tab Informasi, `all` = keduanya (perilaku lama). */
  async markRead(userId: number, kind: ReadKind = 'all'): Promise<void> {
    const sets = [kind !== 'info' ? 'notif_seen_at = now()' : '', kind !== 'notif' ? 'info_seen_at = now()' : ''].filter(Boolean).join(', ')
    await this.pool.query(`UPDATE users SET ${sets} WHERE id = $1`, [userId])
  }
}
