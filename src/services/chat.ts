import type { Pool } from 'pg'
import { AppError, NotFoundError, ValidationError } from '../core/errors.js'
import { isPremiumSql, visibleFrame } from '../core/premium.js'
import { giveawayInfo, type GiveawayInfo } from '../core/giveaway.js'
import { levelFor } from '../core/xp.js'
import type { Hub } from './hub.js'
import { withTopRank, type XpService } from './xp.js'

/** Jumlah pesan yang disimpan & dikirim ke app. Yang lebih lama dihapus otomatis tiap ada pesan baru. */
export const CHAT_KEEP = 200
export const MAX_CHAT = 500
/** Maks. pesan per akun dalam 10 detik (rate limit per IP saja tidak cukup bila IP berganti-ganti / banyak user satu IP). */
const BURST = 5
const LIST_TTL_MS = 5_000

/** Panjang cuplikan pesan yang disimpan pada kutipan balasan. */
const QUOTE_LEN = 120

export interface ChatReplyRef {
  id: number
  /** nama tampilan pengirim pesan yang dibalas */
  userName: string
  /** cuplikan isi pesan yang dibalas (maks. 120 karakter) */
  body: string
  /** id pengirim pesan yang dibalas; 0 bila tidak diketahui (balasan lama yang aslinya sudah dipangkas) */
  userId: number
}

export interface ChatItem {
  id: number
  body: string
  sticker: string | null
  createdAt: number
  /** null = pesan biasa */
  replyTo: ChatReplyRef | null
  /** kartu giveaway Coins; null = pesan biasa */
  giveaway: GiveawayInfo | null
  /** bentuk sama dengan `user` pada komentar, supaya app memakai lencana/level yang sama */
  user: { id: number; username: string; displayName: string; avatarV: number; level: number; verified: boolean; isOwner: boolean; premium: boolean; frame: string; topRank?: number }
}

const SELECT = `SELECT m.id, m.body, m.sticker_url, m.created_at, m.reply_to, m.reply_user, m.reply_body, m.giveaway_id,
                COALESCE(m.reply_user_id, (SELECT q.user_id FROM chat_messages q WHERE q.id = m.reply_to)) AS reply_uid, u.id AS uid, u.username, u.email, u.display_name, u.xp, u.verified, ${isPremiumSql('u')} AS premium, u.frame, u.owned_styles, u.verified_hidden,
                CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END AS avatar_v
                FROM chat_messages m JOIN users u ON u.id = m.user_id`

/** Rapikan pesan: buang karakter kontrol, maks. 1 baris kosong beruntun, wajib 1–500 karakter. */
export function cleanChat(raw: unknown, allowEmpty = false): string {
  const s = String(raw ?? '')
    .replace(/\r\n?/g, '\n')
    // eslint-disable-next-line no-control-regex
    .replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/g, '')
    .replace(/\n{3,}/g, '\n\n')
    .trim()
  if (!s && !allowEmpty) throw new ValidationError('Pesan tidak boleh kosong')
  if (s.length > MAX_CHAT) throw new ValidationError(`Pesan terlalu panjang (maks. ${MAX_CHAT} karakter)`)
  return s
}

/** Pengirim push untuk balasan chat (diimplementasi PushService). */
export interface ChatReplyNotifier {
  chatReply(userId: number, fromName: string, body: string, msgId: number): Promise<boolean>
}

export class ChatService {
  constructor(
    private readonly pool: Pool,
    private readonly ownerEmails: string[] = [],
    private readonly xp?: XpService,
    private readonly push?: ChatReplyNotifier,
    private readonly hub?: Hub
  ) {}

  /** Beri tahu semua koneksi realtime bahwa isi chat berubah (app mengambil ulang daftar). */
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

  /** `CHAT_KEEP` pesan terakhir, urut lama → baru. Satu salinan dipakai bersama semua pembaca selama 5 dtk atau sampai ada pesan masuk/terhapus. */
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
    return withTopRank(this.xp, rows.reverse().map(r => this.item(r, gv)))
  }

  /** Satu pesan lengkap (dipakai setelah giveaway dibuat). */
  async one(id: number): Promise<ChatItem> {
    const { rows } = await this.pool.query(`${SELECT} WHERE m.id = $1`, [id])
    if (!rows[0]) throw new NotFoundError('Pesan tidak ditemukan')
    return (await withTopRank(this.xp, [this.item(rows[0], await this.giveaways(rows))]))[0]
  }

  /** Kirim pesan, lalu langsung hapus semua pesan yang lebih lama dari `CHAT_KEEP` terbaru (tabel tak pernah membengkak). */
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
    // Kutipan diambil dari pesan asli saat ini; bila pesan itu sudah dihapus/dipangkas, balasan ditolak.
    let reply: ChatReplyRef | null = null
    if (replyToId != null) {
      const q = await this.pool.query(`${SELECT} WHERE m.id = $1`, [replyToId])
      if (!q.rows[0]) throw new NotFoundError('Pesan yang dibalas sudah tidak ada')
      const it = this.item(q.rows[0])
      reply = { id: it.id, userName: it.user.displayName || it.user.username, body: (it.body || (it.sticker ? 'Stiker' : q.rows[0].giveaway_id != null ? 'Bagi-bagi Coins' : '')).replace(/\s+/g, ' ').slice(0, QUOTE_LEN), userId: it.user.id }
    }
    const { rows } = await this.pool.query(
      'INSERT INTO chat_messages (user_id, body, reply_to, reply_user, reply_body, reply_user_id, sticker_url) VALUES ($1, $2, $3, $4, $5, $6, $7) RETURNING id',
      [userId, text, reply?.id ?? null, reply?.userName ?? null, reply?.body ?? null, reply?.userId ?? null, stickerUrl]
    )
    // Pemangkasan tak boleh menggagalkan pengiriman; bila gagal, list() tetap hanya memberi 50 dan pangkas berikutnya menyusul.
    await this.pool
      .query('DELETE FROM chat_messages WHERE id <= (SELECT id FROM chat_messages ORDER BY id DESC OFFSET $1 LIMIT 1)', [CHAT_KEEP])
      .catch(() => {})
    const full = await this.pool.query(`${SELECT} WHERE m.id = $1`, [rows[0].id])
    const item = (await withTopRank(this.xp, [this.item(full.rows[0])]))[0]
    this.notify()
    // Beri tahu yang dibalas lewat push (bukan membalas diri sendiri). Fire-and-forget: gagal kirim push tak boleh menggagalkan pesan.
    if (reply && reply.userId > 0 && reply.userId !== userId) {
      void this.push?.chatReply(reply.userId, item.user.displayName || item.user.username, item.body || 'Stiker', item.id).catch(() => {})
    }
    return item
  }

  /** Laporan pesan oleh pengguna; satu laporan per pelapor per pesan, ikut terhapus bersama pesannya. */
  async report(userId: number, id: number): Promise<void> {
    const found = await this.pool.query('SELECT 1 FROM chat_messages WHERE id = $1', [id])
    if (!found.rowCount) throw new NotFoundError('Pesan tidak ditemukan')
    await this.pool.query('INSERT INTO chat_reports (message_id, reporter_id) VALUES ($1, $2) ON CONFLICT DO NOTHING', [id, userId])
  }

  /** Hapus pesan sendiri; owner boleh menghapus pesan siapa pun. */
  async remove(userId: number, isOwner: boolean, id: number): Promise<void> {
    const r = await this.pool.query('DELETE FROM chat_messages WHERE id = $1 AND ($2::boolean OR user_id = $3)', [id, isOwner, userId])
    if (!r.rowCount) throw new NotFoundError('Pesan tidak ditemukan')
    this.notify()
  }
}
