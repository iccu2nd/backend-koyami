import { createHash, createHmac, randomBytes } from 'node:crypto'
import type { FastifyBaseLogger } from 'fastify'
import type { ChapterSummary } from '../core/types.js'

export const pushTopic = (seriesId: string) => 's_' + createHash('sha1').update(seriesId).digest('hex').slice(0, 24)

const num = (s: string) => (Number.isFinite(parseFloat(s)) ? parseFloat(s) : -Infinity)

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
export interface PushRepo {
  pushSettings(): Promise<PushSettings>
  logPush(e: PushLogEntry): Promise<void>
}

export class PushService {
  private messaging?: Promise<Messaging | null>
  private cached?: { at: number; v: PushSettings }

  private readonly topicSecret: string
  constructor(
    private readonly raw: string,
    private readonly log: FastifyBaseLogger,
    private readonly repo: PushRepo,
    topicSecret = '',
    /** Selama masa transisi APK lama: kirim juga ke `u_<id>` TANPA isi pesan. */
    private readonly legacyTopic = true
  ) {
    this.topicSecret = topicSecret || randomBytes(32).toString('hex')
  }

  /** Topic pribadi yang tidak bisa ditebak. Siapa pun yang tahu nama topic FCM bisa berlangganan, jadi namanya harus rahasia. */
  userTopic(userId: number): string {
    return `u_${userId}_${createHmac('sha256', this.topicSecret).update(`push:${userId}`).digest('hex').slice(0, 32)}`
  }

  private async sendUser(m: Messaging, userId: number, msg: { data: Record<string, string>; android: object }): Promise<void> {
    await m.send({ topic: this.userTopic(userId), ...msg })
    if (!this.legacyTopic) return
    const data = { ...msg.data }
    if ('name' in data) data.name = ''
    if ('body' in data) data.body = 'Buka Koyami untuk membaca'
    await m.send({ topic: `u_${userId}`, data, android: msg.android }).catch(() => undefined)
  }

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

  async champion(userId: number, rank: number, seasonXp: number, season: number): Promise<boolean> {
    if (!this.configured) return false
    const st = await this.settings()
    if (!st.enabled) return false
    const m = await this.init()
    if (!m) return false
    await this.sendUser(m, userId, {
      data: { type: 'toprank', rank: String(rank), weekXp: String(seasonXp), season: String(season) },
      android: { priority: 'high', ttl: 3 * 24 * 3600 * 1000 }
    })
    return true
  }

  async ready(): Promise<boolean> {
    if (!this.configured) return false
    if (!(await this.settings()).enabled) return false
    return !!(await this.init())
  }

  async seasonStart(season: number): Promise<boolean> {
    if (!(await this.ready())) return false
    const m = await this.init()
    if (!m) return false
    await m.send({ topic: 'all', data: { type: 'seasonstart', season: String(season) }, android: { priority: 'high', ttl: 2 * 24 * 3600 * 1000 } })
    return true
  }

  async seasonEnding(userId: number, season: number, rank: number, gap: number, daysLeft: number): Promise<boolean> {
    if (!(await this.ready())) return false
    const m = await this.init()
    if (!m) return false
    await this.sendUser(m, userId, {
      data: { type: 'seasonend', season: String(season), rank: String(rank), gap: String(gap), days: String(daysLeft) },
      android: { priority: 'high', ttl: 24 * 3600 * 1000 }
    })
    return true
  }

  async chatReply(userId: number, fromName: string, body: string, msgId: number): Promise<boolean> {
    if (!this.configured) return false
    const st = await this.settings()
    if (!st.enabled) return false
    const m = await this.init()
    if (!m) return false
    await this.sendUser(m, userId, {
      data: { type: 'chatreply', name: fromName.slice(0, 40), body: body.replace(/\s+/g, ' ').slice(0, 120), msgId: String(msgId) },
      android: { priority: 'high', ttl: 3600 * 1000 }
    })
    return true
  }

  async chatMention(userId: number, fromName: string, body: string, msgId: number): Promise<boolean> {
    if (!this.configured) return false
    const st = await this.settings()
    if (!st.enabled) return false
    const m = await this.init()
    if (!m) return false
    await this.sendUser(m, userId, {
      data: { type: 'chatmention', name: fromName.slice(0, 40), body: body.replace(/\s+/g, ' ').slice(0, 120), msgId: String(msgId) },
      android: { priority: 'high', ttl: 3600 * 1000 }
    })
    return true
  }

  async chatEveryone(fromId: number, fromName: string, body: string, msgId: number): Promise<boolean> {
    if (!(await this.ready())) return false
    const m = await this.init()
    if (!m) return false
    await m.send({
      topic: 'all',
      data: { type: 'chatmention', from: String(fromId), name: fromName.slice(0, 40), body: body.replace(/\s+/g, ' ').slice(0, 120), msgId: String(msgId) },
      android: { priority: 'high', ttl: 3600 * 1000 }
    })
    return true
  }

  async commentReply(userId: number, fromName: string, body: string, target: string, commentId: number): Promise<boolean> {
    if (!this.configured) return false
    const st = await this.settings()
    if (!st.enabled) return false
    const m = await this.init()
    if (!m) return false
    await this.sendUser(m, userId, {
      data: { type: 'commentreply', name: fromName.slice(0, 40), body: body.replace(/\s+/g, ' ').slice(0, 120), target, commentId: String(commentId) },
      android: { priority: 'high', ttl: 24 * 3600 * 1000 }
    })
    return true
  }

  async friendRequest(userId: number, fromId: number, fromName: string): Promise<boolean> {
    if (!this.configured) return false
    const st = await this.settings()
    if (!st.enabled) return false
    const m = await this.init()
    if (!m) return false
    await this.sendUser(m, userId, {
      data: { type: 'friendreq', name: fromName.slice(0, 40), fromId: String(fromId) },
      android: { priority: 'high', ttl: 3 * 24 * 3600 * 1000 }
    })
    return true
  }

  async directMessage(userId: number, fromId: number, fromName: string, body: string, msgId: number): Promise<boolean> {
    if (!this.configured) return false
    const st = await this.settings()
    if (!st.enabled) return false
    const m = await this.init()
    if (!m) return false
    await this.sendUser(m, userId, {
      data: { type: 'dm', fromId: String(fromId), name: fromName.slice(0, 40), body: body.replace(/\s+/g, ' ').slice(0, 120), msgId: String(msgId) },
      android: { priority: 'high', ttl: 3600 * 1000 }
    })
    return true
  }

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
