import type { Pool } from 'pg'
import { AppError, NotFoundError, ValidationError } from '../core/errors.js'
import { isPremiumSql, visibleFrame } from '../core/premium.js'
import { giveawayInfo, type GiveawayInfo } from '../core/giveaway.js'
import { levelFor } from '../core/xp.js'
import type { Hub } from './hub.js'
import { cleanEmoji } from '../core/emoji.js'
import { withTopRank, type XpService } from './xp.js'

export const CHAT_KEEP = 200
export const MAX_CHAT = 500
const BURST = 5
const LIST_TTL_MS = 5_000

const QUOTE_LEN = 120

export interface ChatPin {
  messageId: number
  body: string
  sticker: string | null
  userId: number
  userName: string
  pinnedAt: number
}

export interface ChatReplyRef {
  id: number
  userName: string
  body: string
  userId: number
}

export interface ChatReaction { emoji: string; count: number; mine: boolean }

export interface ChatItem {
  reactions?: ChatReaction[]
  id: number
  body: string
  sticker: string | null
  createdAt: number
  replyTo: ChatReplyRef | null
  giveaway: GiveawayInfo | null
  user: { id: number; username: string; displayName: string; avatarV: number; level: number; verified: boolean; isOwner: boolean; premium: boolean; frame: string; topRank?: number }
}

const SELECT = `SELECT m.id, m.body, m.sticker_url, m.created_at, m.reply_to, m.reply_user, m.reply_body, m.giveaway_id,
                COALESCE(m.reply_user_id, (SELECT q.user_id FROM chat_messages q WHERE q.id = m.reply_to)) AS reply_uid, u.id AS uid, u.username, u.email, u.display_name, u.xp, u.verified, ${isPremiumSql('u')} AS premium, u.frame, u.owned_styles, u.verified_hidden,
                CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END AS avatar_v
                FROM chat_messages m JOIN users u ON u.id = m.user_id`

export function cleanChat(raw: unknown, allowEmpty = false): string {
  const s = String(raw ?? '')
    .replace(/\r\n?/g, '\n')
    .replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/g, '')
    .replace(/\n{3,}/g, '\n\n')
    .trim()
  if (!s && !allowEmpty) throw new ValidationError('Pesan tidak boleh kosong')
  if (s.length > MAX_CHAT) throw new ValidationError(`Pesan terlalu panjang (maks. ${MAX_CHAT} karakter)`)
  return s
}

export interface ChatReplyNotifier {
  chatReply(userId: number, fromName: string, body: string, msgId: number): Promise<boolean>
  chatMention?(userId: number, fromName: string, body: string, msgId: number): Promise<boolean>
  chatEveryone?(fromId: number, fromName: string, body: string, msgId: number): Promise<boolean>
}

const MAX_MENTIONS = 5
const EVERYONE_RE = /(?<![A-Za-z0-9@])@everyone(?![A-Za-z0-9])/i
const EVERYONE_COOLDOWN_MS = 10 * 60_000
const MENTION_RE = /(?<![A-Za-z0-9@])@([A-Za-z0-9]{3,20})(?![A-Za-z0-9])/g

/** Username yang disebut dengan @ di dalam pesan (huruf kecil, unik, maks. MAX_MENTIONS). Aturannya sama dengan USERNAME_RE. */
export function extractMentions(text: string): string[] {
  const out = new Set<string>()
  for (const m of text.matchAll(MENTION_RE)) {
    out.add(m[1].toLowerCase())
    if (out.size >= MAX_MENTIONS) break
  }
  return [...out]
}

/** Tag di chat disimpan sebagai `@[Nama|id]` (tidak ada username lagi). */
const TAG_RE = /@\[([^\]|\n]{1,40})\|(\d{1,10})\]/g
export const plainTags = (text: string): string => text.replace(TAG_RE, '@$1')
export const taggedIds = (text: string): number[] => [...new Set([...text.matchAll(TAG_RE)].map(m => Number(m[2])))].filter(n => n > 0 && n <= 2147483647).slice(0, MAX_MENTIONS)

export class ChatService {
  private everyoneAt = 0

  constructor(
    private readonly pool: Pool,
    private readonly ownerEmails: string[] = [],
    private readonly xp?: XpService,
    private readonly push?: ChatReplyNotifier,
    private readonly hub?: Hub
  ) {}

  notify(): void {
    this.listCache = undefined
    this.listPending = undefined
    this.listVer++
    this.hub?.broadcast({ t: 'chat' })
  }

  private async giveaways(rows: any[]): Promise<Map<number, GiveawayInfo>> {
    const ids = [...new Set(rows.filter(r => r.giveaway_id != null).map(r => Number(r.giveaway_id)))]
    const out = new Map<number, GiveawayInfo>()
    if (!ids.length) return out
    const { rows: g } = await this.pool.query('SELECT id, total, winners, mode, claimed, status, expires_at FROM giveaways WHERE id = ANY($1::bigint[])', [ids])
    for (const r of g) out.set(Number(r.id), giveawayInfo(r))
    return out
  }

  private item(r: any, gv: Map<number, GiveawayInfo> = new Map()): ChatItem {
    const email = String(r.email ?? '').toLowerCase()
    const isOwner = !!email && this.ownerEmails.includes(email)
    return {
      id: Number(r.id),
      body: r.body,
      sticker: r.sticker_url ? String(r.sticker_url) : null,
      createdAt: new Date(r.created_at).getTime(),
      replyTo: r.reply_to != null ? { id: Number(r.reply_to), userName: r.reply_user ?? '', body: r.reply_body ?? '', userId: Number(r.reply_uid ?? 0) } : null,
      giveaway: r.giveaway_id != null ? (gv.get(Number(r.giveaway_id)) ?? null) : null,
      user: {
        id: Number(r.uid), username: r.username, displayName: r.display_name ?? '', avatarV: Number(r.avatar_v ?? 0),
        level: levelFor(Number(r.xp ?? 0)).level, verified: (r.verified === true || isOwner) && r.verified_hidden !== true, isOwner, premium: r.premium === true, frame: visibleFrame(r.premium === true, r.frame, r.owned_styles)
      }
    }
  }

  private listCache?: { at: number; data: ChatItem[] }
  private listPending?: Promise<ChatItem[]>
  private listVer = 0

  list(): Promise<ChatItem[]> {
    const c = this.listCache
    if (c && Date.now() - c.at < LIST_TTL_MS) return Promise.resolve(c.data)
    if (this.listPending) return this.listPending
    const ver = this.listVer
    const p: Promise<ChatItem[]> = this.loadList()
      .then(data => {
        if (ver === this.listVer) this.listCache = { at: Date.now(), data }
        return data
      })
      .finally(() => {
        if (this.listPending === p) this.listPending = undefined
      })
    this.listPending = p
    return p
  }

  private async loadList(): Promise<ChatItem[]> {
    const { rows } = await this.pool.query(`${SELECT} ORDER BY m.id DESC LIMIT $1`, [CHAT_KEEP])
    const gv = await this.giveaways(rows)
    const items = rows.reverse().map(r => this.item(r, gv))
    const counts = await this.reactionCounts(items.map(i => i.id))
    for (const it of items) it.reactions = counts.get(it.id) ?? []
    return withTopRank(this.xp, items)
  }

  private async reactionCounts(ids: number[]): Promise<Map<number, ChatReaction[]>> {
    const out = new Map<number, ChatReaction[]>()
    if (!ids.length) return out
    const { rows } = await this.pool.query('SELECT message_id, emoji, count(*)::int AS n FROM chat_reactions WHERE message_id = ANY($1::bigint[]) GROUP BY message_id, emoji ORDER BY n DESC, emoji', [ids])
    for (const r of rows) {
      if (!r.emoji) continue
      const id = Number(r.message_id)
      out.set(id, [...(out.get(id) ?? []), { emoji: String(r.emoji), count: Number(r.n), mine: false }])
    }
    return out
  }

  /** Daftar publik (di-cache) ditambah tanda `mine` untuk pembaca yang login. */
  async listFor(userId: number | null): Promise<ChatItem[]> {
    const data = await this.list()
    if (!userId) return data
    const gvIds = data.flatMap(m => (m.giveaway ? [m.giveaway.id] : []))
    const [reacted, claimed] = await Promise.all([
      this.pool.query('SELECT message_id, emoji FROM chat_reactions WHERE user_id = $1', [userId]),
      gvIds.length ? this.pool.query('SELECT giveaway_id, amount FROM giveaway_claims WHERE user_id = $1 AND giveaway_id = ANY($2::bigint[])', [userId, gvIds]) : { rows: [] }
    ])
    if (!reacted.rows.length && !claimed.rows.length) return data
    const mine = new Map(reacted.rows.map(r => [Number(r.message_id), String(r.emoji)]))
    const got = new Map<number, number>(claimed.rows.map((r: { giveaway_id: unknown; amount: unknown }) => [Number(r.giveaway_id), Number(r.amount)]))
    return data.map(m => {
      const amount = m.giveaway ? got.get(m.giveaway.id) : undefined
      if (!mine.has(m.id) && amount === undefined) return m
      return {
        ...m,
        reactions: mine.has(m.id) ? (m.reactions ?? []).map(x => ({ ...x, mine: x.emoji === mine.get(m.id) })) : m.reactions,
        giveaway: amount === undefined ? m.giveaway : { ...m.giveaway!, mine: amount }
      }
    })
  }

  /** Siapa saja yang bereaksi pada satu pesan. */
  async reactors(id: number): Promise<{ userId: number; name: string; avatarV: number; emoji: string }[]> {
    const { rows } = await this.pool.query(
      `SELECT u.id, u.username, u.display_name, CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END AS avatar_v, r.emoji
         FROM chat_reactions r JOIN users u ON u.id = r.user_id WHERE r.message_id = $1 ORDER BY r.emoji, u.id LIMIT 200`,
      [id]
    )
    return rows.map(r => ({ userId: Number(r.id), name: String(r.display_name || r.username), avatarV: Number(r.avatar_v ?? 0), emoji: String(r.emoji) }))
  }

  /** Satu reaksi per orang per pesan; emoji kosong = cabut. */
  async react(userId: number, id: number, emoji: unknown): Promise<ChatReaction[]> {
    const e = cleanEmoji(emoji)
    const found = await this.pool.query('SELECT 1 FROM chat_messages WHERE id = $1', [id])
    if (!found.rowCount) throw new NotFoundError('Pesan tidak ditemukan')
    if (e) await this.pool.query('INSERT INTO chat_reactions (message_id, user_id, emoji) VALUES ($1, $2, $3) ON CONFLICT (message_id, user_id) DO UPDATE SET emoji = EXCLUDED.emoji', [id, userId, e])
    else await this.pool.query('DELETE FROM chat_reactions WHERE message_id = $1 AND user_id = $2', [id, userId])
    this.notify()
    const list = (await this.reactionCounts([id])).get(id) ?? []
    return list.map(x => ({ ...x, mine: x.emoji === e }))
  }

  async one(id: number): Promise<ChatItem> {
    const { rows } = await this.pool.query(`${SELECT} WHERE m.id = $1`, [id])
    if (!rows[0]) throw new NotFoundError('Pesan tidak ditemukan')
    return (await withTopRank(this.xp, [this.item(rows[0], await this.giveaways(rows))]))[0]
  }

  async add(userId: number, body: unknown, replyToId?: number | null, stickerId?: number | null): Promise<ChatItem> {
    let stickerUrl: string | null = null
    if (stickerId != null) {
      const { rows: sr } = await this.pool.query('SELECT url FROM stickers WHERE id = $1', [stickerId])
      if (!sr[0]) throw new ValidationError('Stiker tidak ditemukan')
      stickerUrl = String(sr[0].url)
    }
    const text = cleanChat(body, !!stickerUrl)
    const recent = await this.pool.query("SELECT count(*)::int AS n FROM chat_messages WHERE user_id = $1 AND created_at > now() - interval '10 seconds'", [userId])
    if (Number(recent.rows[0]?.n ?? 0) >= BURST) throw new AppError(429, 'RATE_LIMITED', 'Terlalu cepat, tunggu sebentar sebelum mengirim lagi')
    let everyone = false
    if (EVERYONE_RE.test(text)) {
      const { rows: u } = await this.pool.query('SELECT email FROM users WHERE id = $1', [userId])
      everyone = this.ownerEmails.includes(String(u[0]?.email ?? '').toLowerCase())
      if (everyone && Date.now() - this.everyoneAt < EVERYONE_COOLDOWN_MS) throw new AppError(429, 'RATE_LIMITED', '@everyone hanya bisa dipakai 10 menit sekali')
    }
    let reply: ChatReplyRef | null = null
    if (replyToId != null) {
      const q = await this.pool.query(`${SELECT} WHERE m.id = $1`, [replyToId])
      if (!q.rows[0]) throw new NotFoundError('Pesan yang dibalas sudah tidak ada')
      const it = this.item(q.rows[0])
      reply = { id: it.id, userName: it.user.displayName || it.user.username, body: (plainTags(it.body) || (it.sticker ? 'Stiker' : q.rows[0].giveaway_id != null ? 'Bagi-bagi Coins' : '')).replace(/\s+/g, ' ').slice(0, QUOTE_LEN), userId: it.user.id }
    }
    const { rows } = await this.pool.query(
      'INSERT INTO chat_messages (user_id, body, reply_to, reply_user, reply_body, reply_user_id, sticker_url) VALUES ($1, $2, $3, $4, $5, $6, $7) RETURNING id',
      [userId, text, reply?.id ?? null, reply?.userName ?? null, reply?.body ?? null, reply?.userId ?? null, stickerUrl]
    )
    await this.pool
      .query('DELETE FROM chat_messages WHERE id <= (SELECT id FROM chat_messages ORDER BY id DESC OFFSET $1 LIMIT 1)', [CHAT_KEEP])
      .catch(() => {})
    const full = await this.pool.query(`${SELECT} WHERE m.id = $1`, [rows[0].id])
    const item = (await withTopRank(this.xp, [this.item(full.rows[0])]))[0]
    this.notify()
    if (reply && reply.userId > 0 && reply.userId !== userId) {
      void this.push?.chatReply(reply.userId, item.user.displayName || item.user.username, plainTags(item.body) || 'Stiker', item.id).catch(() => {})
    }
    if (everyone) {
      this.everyoneAt = Date.now()
      void this.push?.chatEveryone?.(userId, item.user.displayName || item.user.username, plainTags(item.body), item.id).catch(() => {})
    }
    const tagged = everyone ? [] : taggedIds(text)
    if (tagged.length) void this.notifyMentions(userId, tagged, reply?.userId ?? 0, item).catch(() => {})
    return item
  }

  /** Kirim notifikasi ke akun yang disebut. Diri sendiri dan yang sudah diberi tahu lewat balasan dilewati. */
  private async notifyMentions(fromId: number, ids: number[], replyUserId: number, item: ChatItem): Promise<void> {
    const { rows } = await this.pool.query('SELECT id FROM users WHERE id = ANY($1::int[]) AND id <> $2 LIMIT $3', [ids, fromId, MAX_MENTIONS])
    const from = item.user.displayName || item.user.username
    for (const r of rows) {
      const uid = Number(r.id)
      if (uid === replyUserId) continue
      await this.push?.chatMention?.(uid, from, plainTags(item.body) || 'Stiker', item.id).catch(() => {})
    }
  }

  /** Pesan tersemat saat ini (atau null). Salinan, jadi tetap ada walau pesan aslinya sudah dipangkas. */
  async getPin(): Promise<ChatPin | null> {
    const { rows } = await this.pool.query('SELECT message_id, body, sticker_url, user_id, user_name, pinned_at FROM chat_pin WHERE id = 1')
    const r = rows[0]
    if (!r) return null
    return {
      messageId: Number(r.message_id),
      body: String(r.body ?? ''),
      sticker: r.sticker_url ? String(r.sticker_url) : null,
      userId: Number(r.user_id ?? 0),
      userName: String(r.user_name ?? ''),
      pinnedAt: new Date(r.pinned_at).getTime()
    }
  }

  /** Sematkan pesan (menggantikan yang lama). Hanya owner. */
  async pin(userId: number, isOwner: boolean, id: number): Promise<ChatPin> {
    if (!isOwner) throw new AppError(403, 'FORBIDDEN', 'Hanya owner yang boleh menyematkan pesan')
    const { rows } = await this.pool.query(`${SELECT} WHERE m.id = $1`, [id])
    if (!rows[0]) throw new NotFoundError('Pesan tidak ditemukan')
    const it = this.item(rows[0])
    const body = it.body || (rows[0].giveaway_id != null ? 'Bagi-bagi Coins' : '')
    await this.pool.query(
      `INSERT INTO chat_pin (id, message_id, body, sticker_url, user_id, user_name, pinned_by, pinned_at)
       VALUES (1, $1, $2, $3, $4, $5, $6, now())
       ON CONFLICT (id) DO UPDATE SET message_id = $1, body = $2, sticker_url = $3, user_id = $4, user_name = $5, pinned_by = $6, pinned_at = now()`,
      [it.id, body, it.sticker, it.user.id, it.user.displayName || it.user.username, userId]
    )
    this.notify()
    return (await this.getPin()) as ChatPin
  }

  async unpin(isOwner: boolean): Promise<void> {
    if (!isOwner) throw new AppError(403, 'FORBIDDEN', 'Hanya owner yang boleh melepas sematan')
    await this.pool.query('DELETE FROM chat_pin WHERE id = 1')
    this.notify()
  }

  async report(userId: number, id: number, reason?: string): Promise<void> {
    const code = ['spam', 'harassment', 'inappropriate', 'spoiler'].includes(reason ?? '') ? reason : 'other'
    const found = await this.pool.query('SELECT 1 FROM chat_messages WHERE id = $1', [id])
    if (!found.rowCount) throw new NotFoundError('Pesan tidak ditemukan')
    await this.pool.query('INSERT INTO chat_reports (message_id, reporter_id, reason) VALUES ($1, $2, $3) ON CONFLICT (message_id, reporter_id) DO UPDATE SET reason = EXCLUDED.reason', [id, userId, code])
  }

  async remove(userId: number, isOwner: boolean, id: number): Promise<void> {
    const r = await this.pool.query('DELETE FROM chat_messages WHERE id = $1 AND ($2::boolean OR user_id = $3)', [id, isOwner, userId])
    if (!r.rowCount) throw new NotFoundError('Pesan tidak ditemukan')
    await this.pool.query('DELETE FROM chat_pin WHERE message_id = $1', [id]).catch(() => {})
    this.notify()
  }
}
