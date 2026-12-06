import { createHash } from 'node:crypto'
import type { FastifyBaseLogger } from 'fastify'
import type { ChapterSummary } from '../core/types.js'

export const pushTopic = (seriesId: string) => 's_' + createHash('sha1').update(seriesId).digest('hex').slice(0, 24)

const num = (s: string) => (Number.isFinite(parseFloat(s)) ? parseFloat(s) : -Infinity)

/** Chapter terbaru dari daftar chapter baru (nomor terbesar; bila tidak ada nomor, yang terakhir). */
export function newestOf(chapters: ChapterSummary[]): ChapterSummary | undefined {
  return chapters.reduce<ChapterSummary | undefined>((best, c) => (!best || num(c.number) >= num(best.number) ? c : best), undefined)
}

interface Messaging {
  send(m: unknown): Promise<string>
}

export interface PushSettings {
  enabled: boolean
  newChapter: boolean
}
export interface PushLogEntry {
  kind: 'broadcast' | 'chapter'
  title: string
  body: string
  seriesId: string | null
  ok: boolean
  error: string | null
}
/** Penyimpanan pengaturan & riwayat (diimplementasi PgStore). */
export interface PushRepo {
  pushSettings(): Promise<PushSettings>
  logPush(e: PushLogEntry): Promise<void>
}

/**
 * Push realtime lewat Firebase Cloud Messaging. Aktif hanya bila FIREBASE_SERVICE_ACCOUNT diisi
 * (JSON service account, mentah atau base64); pengaturan hidup/mati diatur dari panel admin.
 *  - chapter baru: pesan data-only ke topic komik (`s_<sha1>`), app yang mem-bookmark komik itu sudah subscribe
 *  - broadcast manual dari admin: topic `all`, semua perangkat subscribe
 */
export class PushService {
  private messaging?: Promise<Messaging | null>
  private cached?: { at: number; v: PushSettings }

  constructor(private readonly raw: string, private readonly log: FastifyBaseLogger, private readonly repo: PushRepo) {}

  get configured() {
    return !!this.raw
  }

  invalidate() {
    this.cached = undefined
  }

  async settings(): Promise<PushSettings> {
    if (this.cached && Date.now() - this.cached.at < 15_000) return this.cached.v
    const v = await this.repo.pushSettings().catch(() => ({ enabled: true, newChapter: true }))
    this.cached = { at: Date.now(), v }
    return v
  }

  private init(): Promise<Messaging | null> {
    this.messaging ??= (async () => {
      try {
        const text = this.raw.trim().startsWith('{') ? this.raw : Buffer.from(this.raw, 'base64').toString('utf8')
        const cred = JSON.parse(text)
        const [{ initializeApp, cert, getApps }, { getMessaging }] = await Promise.all([import('firebase-admin/app'), import('firebase-admin/messaging')])
        const app = getApps()[0] ?? initializeApp({ credential: cert(cred) })
        return getMessaging(app) as unknown as Messaging
      } catch (e) {
        this.log.warn({ err: (e as Error).message }, 'push: firebase init failed, push dinonaktifkan')
        return null
      }
    })()
    return this.messaging
  }

  async newChapter(series: { id: string; title: string }, chapters: ChapterSummary[]): Promise<void> {
    if (!this.configured) return
    const ch = newestOf(chapters)
    if (!ch) return
    const st = await this.settings()
    if (!st.enabled || !st.newChapter) return
    const m = await this.init()
    if (!m) return
    try {
      await m.send({
        topic: pushTopic(series.id),
        data: { type: 'chapter', seriesId: series.id, title: series.title, chapter: ch.number, chapterId: ch.id },
        android: { priority: 'high', ttl: 24 * 3600 * 1000 }
      })
    } catch (e) {
      const err = (e as Error).message
      this.log.warn({ series: series.id, err }, 'push: send failed')
      await this.repo.logPush({ kind: 'chapter', title: series.title, body: `Chapter ${ch.number}`, seriesId: series.id, ok: false, error: err }).catch(() => undefined)
    }
  }

  /**
   * Beri tahu satu juara papan XP season. Pesan data-only ke topic pribadi `u_<id>` (app subscribe saat login);
   * teks notifikasinya dirangkai di app. Mengembalikan false bila push belum siap / dimatikan (supaya dicoba lagi nanti), melempar bila kirim gagal.
   */
  async champion(userId: number, rank: number, seasonXp: number, season: number): Promise<boolean> {
    if (!this.configured) return false
    const st = await this.settings()
    if (!st.enabled) return false
    const m = await this.init()
    if (!m) return false
    await m.send({
      topic: `u_${userId}`,
      data: { type: 'toprank', rank: String(rank), weekXp: String(seasonXp), season: String(season) },
      android: { priority: 'high', ttl: 3 * 24 * 3600 * 1000 }
    })
    return true
  }

  /** Push massal & personal musim ini boleh dikirim? (FCM terpasang, push dinyalakan admin, klien siap) */
  async ready(): Promise<boolean> {
    if (!this.configured) return false
    if (!(await this.settings()).enabled) return false
    return !!(await this.init())
  }

  /** Season baru dimulai: siaran ke semua perangkat (topic `all`); teksnya dirangkai di app. */
  async seasonStart(season: number): Promise<boolean> {
    if (!(await this.ready())) return false
    const m = await this.init()
    if (!m) return false
    await m.send({ topic: 'all', data: { type: 'seasonstart', season: String(season) }, android: { priority: 'high', ttl: 2 * 24 * 3600 * 1000 } })
    return true
  }

  /** Season segera berakhir, personal ke `u_<id>`: peringkatmu, selisih XP untuk melewati yang di atas (0 = sudah #1), sisa hari. */
  async seasonEnding(userId: number, season: number, rank: number, gap: number, daysLeft: number): Promise<boolean> {
    if (!(await this.ready())) return false
    const m = await this.init()
    if (!m) return false
    await m.send({
      topic: `u_${userId}`,
      data: { type: 'seasonend', season: String(season), rank: String(rank), gap: String(gap), days: String(daysLeft) },
      android: { priority: 'high', ttl: 24 * 3600 * 1000 }
    })
    return true
  }

  /**
   * Beri tahu pemilik pesan Global Chat bahwa ada yang membalasnya. Data-only ke topic pribadi `u_<id>` (app subscribe saat login);
   * teks notifikasinya dirangkai di app. Mengembalikan false bila push belum siap / dimatikan, melempar bila kirim gagal.
   */
  async chatReply(userId: number, fromName: string, body: string, msgId: number): Promise<boolean> {
    if (!this.configured) return false
    const st = await this.settings()
    if (!st.enabled) return false
    const m = await this.init()
    if (!m) return false
    await m.send({
      topic: `u_${userId}`,
      data: { type: 'chatreply', name: fromName.slice(0, 40), body: body.replace(/\s+/g, ' ').slice(0, 120), msgId: String(msgId) },
      android: { priority: 'high', ttl: 3600 * 1000 }
    })
    return true
  }

  /**
   * Beri tahu penulis komentar bahwa ada yang membalasnya. Data-only ke topic pribadi `u_<id>`; teks notifikasi dirangkai di app.
   * Mengembalikan false bila push belum siap / dimatikan, melempar bila kirim gagal.
   */
  async commentReply(userId: number, fromName: string, body: string, target: string, commentId: number): Promise<boolean> {
    if (!this.configured) return false
    const st = await this.settings()
    if (!st.enabled) return false
    const m = await this.init()
    if (!m) return false
    await m.send({
      topic: `u_${userId}`,
      data: { type: 'commentreply', name: fromName.slice(0, 40), body: body.replace(/\s+/g, ' ').slice(0, 120), target, commentId: String(commentId) },
      android: { priority: 'high', ttl: 24 * 3600 * 1000 }
    })
    return true
  }

  /**
   * Beri tahu seseorang bahwa ada yang mengirim permintaan pertemanan. Data-only ke topic pribadi `u_<id>`;
   * teks notifikasinya dirangkai di app, ketuk = buka halaman permintaan teman. Mengembalikan false bila push belum siap / dimatikan.
   */
  async friendRequest(userId: number, fromId: number, fromName: string): Promise<boolean> {
    if (!this.configured) return false
    const st = await this.settings()
    if (!st.enabled) return false
    const m = await this.init()
    if (!m) return false
    await m.send({
      topic: `u_${userId}`,
      data: { type: 'friendreq', name: fromName.slice(0, 40), fromId: String(fromId) },
      android: { priority: 'high', ttl: 3 * 24 * 3600 * 1000 }
    })
    return true
  }

  /**
   * Beri tahu seseorang bahwa temannya mengirim pesan pribadi. Data-only ke topic pribadi `u_<id>`;
   * teks notifikasinya dirangkai di app, ketuk = buka chat dengan pengirim. Mengembalikan false bila push belum siap / dimatikan.
   */
  async directMessage(userId: number, fromId: number, fromName: string, body: string, msgId: number): Promise<boolean> {
    if (!this.configured) return false
    const st = await this.settings()
    if (!st.enabled) return false
    const m = await this.init()
    if (!m) return false
    await m.send({
      topic: `u_${userId}`,
      data: { type: 'dm', fromId: String(fromId), name: fromName.slice(0, 40), body: body.replace(/\s+/g, ' ').slice(0, 120), msgId: String(msgId) },
      android: { priority: 'high', ttl: 3600 * 1000 }
    })
    return true
  }

  /** Kirim notifikasi manual ke semua perangkat. Melempar Error berpesan jelas bila push belum siap / dimatikan. */
  async broadcast(p: { title: string; body: string; seriesId?: string | null }): Promise<void> {
    if (!this.configured) throw new Error('FIREBASE_SERVICE_ACCOUNT belum diisi di server')
    const st = await this.settings()
    if (!st.enabled) throw new Error('Push sedang dimatikan di pengaturan')
    const m = await this.init()
    if (!m) throw new Error('Firebase gagal diinisialisasi, cek FIREBASE_SERVICE_ACCOUNT')
    const entry = { kind: 'broadcast' as const, title: p.title, body: p.body, seriesId: p.seriesId ?? null }
    try {
      const data: Record<string, string> = { type: 'broadcast', title: p.title, body: p.body }
      if (p.seriesId) data.seriesId = p.seriesId
      await m.send({ topic: 'all', data, android: { priority: 'high', ttl: 24 * 3600 * 1000 } })
      await this.repo.logPush({ ...entry, ok: true, error: null }).catch(() => undefined)
    } catch (e) {
      const err = (e as Error).message
      await this.repo.logPush({ ...entry, ok: false, error: err }).catch(() => undefined)
      throw new Error(`Gagal mengirim: ${err}`)
    }
  }
}
