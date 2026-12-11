import { createHash } from 'node:crypto'
import { readFile } from 'node:fs/promises'
import { join } from 'node:path'
import type { PgStore } from '../db/store.js'
import type { AnnouncementRepo } from './announcements.js'
import type { PopupRepo } from './popups.js'
import type { StorageManager } from './storage/manager.js'

export interface TelegramCfg { token: string; adminIds: number[]; backupDir: string; ownerEmails: string[]; backupEveryMs: number }
interface Deps { pool: { query(q: string, p?: unknown[]): Promise<{ rows: any[] }> }; store: PgStore; announcements: AnnouncementRepo; popups: PopupRepo; storage: StorageManager; redis: { ping(): Promise<string> }; log: { info(o: object, m?: string): void; warn(o: object, m?: string): void } }

const HELP = [
  'Admin Koyami',
  '',
  '/id - lihat id telegram kamu',
  '/status - cek db, redis, storage',
  '/stats - ringkasan data',
  '/cari <kata> - cari user',
  '/user <id>',
  '/ban <id> [alasan]',
  '/unban <id>',
  '/mute <id> [hari] [alasan]',
  '/unmute <id>',
  '/premium <id> on|off',
  '/verif <id> on|off',
  '/xp <id> +N | -N | =N',
  '/info judul | isi',
  '/popup judul | isi',
  '/hapusinfo <id>',
  '/hapuspopup <id>',
  '/bersihchat ya',
  '/backup - buat & kirim backup'
].join('\n')

const MAX_PART = 45 * 1024 * 1024
const onOff = (s?: string) => (s === 'on' || s === '1' || s === 'ya' ? true : s === 'off' || s === '0' || s === 'tidak' ? false : undefined)
const userLine = (u: any) => `#${u.id} @${u.username}${u.displayName ? ` (${u.displayName})` : ''} xp ${u.xp}${u.isOwner ? ' owner' : ''}${u.banned || u.bannedAt ? ' BAN' : ''}${u.premium ? ' premium' : ''}${u.verified ? ' verif' : ''}`

export class TelegramBot {
  private running = false
  private offset = 0
  private abort?: AbortController
  private busy = false
  private timer?: ReturnType<typeof setInterval>

  constructor(private readonly cfg: TelegramCfg, private readonly d: Deps) {}

  private api(method: string, body?: unknown, signal?: AbortSignal) {
    return fetch(`https://api.telegram.org/bot${this.cfg.token}/${method}`, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify(body ?? {}),
      signal
    }).then(r => r.json() as Promise<{ ok: boolean; result?: any; description?: string; error_code?: number }>)
  }

  async send(chat: number, text: string) {
    if (!text) text = '-'
    for (let i = 0; i < text.length; i += 3800) {
      const r = await this.api('sendMessage', { chat_id: chat, text: text.slice(i, i + 3800) }).catch(e => ({ ok: false, description: (e as Error).message }))
      if (!r.ok) this.d.log.warn({ chat, err: r.description }, 'telegram sendMessage gagal')
    }
  }

  private async sendFile(chat: number, name: string, data: Buffer, caption: string): Promise<number> {
    const form = new FormData()
    form.set('chat_id', String(chat))
    form.set('caption', caption)
    form.set('document', new Blob([new Uint8Array(data)]), name)
    const r = await fetch(`https://api.telegram.org/bot${this.cfg.token}/sendDocument`, { method: 'POST', body: form })
    const j = (await r.json()) as { ok: boolean; description?: string; result?: { message_id: number } }
    if (!j.ok || !j.result) throw new Error(j.description ?? 'gagal kirim file')
    return j.result.message_id
  }

  private async getState(k: string): Promise<string | undefined> {
    await this.d.pool.query('CREATE TABLE IF NOT EXISTS tg_state (k text PRIMARY KEY, v text NOT NULL)')
    return (await this.d.pool.query('SELECT v FROM tg_state WHERE k = $1', [k])).rows[0]?.v
  }

  private async setState(k: string, v: string) {
    await this.d.pool.query('INSERT INTO tg_state (k, v) VALUES ($1, $2) ON CONFLICT (k) DO UPDATE SET v = EXCLUDED.v', [k, v])
  }

  private async pushBackup(): Promise<string> {
    const r = await this.d.storage.backup()
    const data = await readFile(join(this.cfg.backupDir, r.name))
    const parts = Math.max(1, Math.ceil(data.length / MAX_PART))
    const caption = `${r.name}\n` + Object.entries(r.counts).map(([k, v]) => `${k}: ${v}`).join(', ')
    const sent: { chat: number; id: number }[] = []
    for (const chat of this.cfg.adminIds.slice(0, 1)) {
      for (let i = 0; i < parts; i++) sent.push({ chat, id: await this.sendFile(chat, parts === 1 ? r.name : `${r.name}.part${String(i + 1).padStart(2, '0')}`, data.subarray(i * MAX_PART, (i + 1) * MAX_PART), parts === 1 ? caption : `${caption}\nbagian ${i + 1}/${parts}`) })
    }
    const old: { chat: number; id: number }[] = JSON.parse((await this.getState('msgs').catch(() => undefined)) ?? '[]')
    await this.setState('msgs', JSON.stringify(sent))
    await this.setState('last', String(Date.now()))
    for (const m of old) await this.api('deleteMessage', { chat_id: m.chat, message_id: m.id }).catch(() => {})
    return parts > 1 ? `${r.name} (${parts} bagian)` : r.name
  }

  private async tick() {
    if (this.busy || !this.cfg.backupEveryMs) return
    const last = Number((await this.getState('last').catch(() => undefined)) ?? 0)
    if (Date.now() - last < this.cfg.backupEveryMs) return
    this.busy = true
    try {
      await this.pushBackup()
    } catch (e) {
      this.d.log.warn({ err: (e as Error).message }, 'telegram backup gagal')
      await this.send(this.cfg.adminIds[0], `Backup otomatis gagal: ${(e as Error).message}`)
    } finally {
      this.busy = false
    }
  }

  start() {
    if (this.running) return
    this.running = true
    void this.loop()
    this.timer = setInterval(() => void this.tick(), 10 * 60_000)
    setTimeout(() => void this.tick(), 60_000)
  }

  /** Secret header webhook, diturunkan dari token (tanpa env tambahan). */
  get webhookSecret() {
    return createHash('sha256').update(`koyami-tg:${this.cfg.token}`).digest('hex').slice(0, 48)
  }

  /** Mode serverless: pasang webhook ke url publik (dilewati bila sudah sama). */
  async ensureWebhook(url: string) {
    const info = await this.api('getWebhookInfo')
    if (info.ok && info.result?.url === url) return
    const r = await this.api('setWebhook', { url, secret_token: this.webhookSecret, allowed_updates: ['message'], drop_pending_updates: true })
    if (!r.ok) throw new Error(r.description ?? 'setWebhook gagal')
    this.d.log.info({ url }, 'telegram webhook dipasang')
  }

  /** Dipanggil route webhook (serverless): proses satu update sampai selesai. */
  async handleUpdate(u: any) {
    await this.handle(u).catch(e => this.d.log.warn({ err: (e as Error).message }, 'telegram handle'))
  }

  stop() {
    this.running = false
    if (this.timer) clearInterval(this.timer)
    this.abort?.abort()
  }

  private async loop() {
    const me = await this.api('getMe').catch(e => ({ ok: false, description: (e as Error).message }) as any)
    if (!me.ok) this.d.log.warn({ err: me.description }, 'telegram getMe gagal: cek TELEGRAM_BOT_TOKEN & akses ke api.telegram.org')
    else this.d.log.info({ bot: me.result?.username, admins: this.cfg.adminIds.length }, 'telegram bot aktif (long polling)')
    const dw = await this.api('deleteWebhook').catch(e => ({ ok: false, description: (e as Error).message }) as any)
    if (!dw.ok) this.d.log.warn({ err: dw.description }, 'telegram deleteWebhook gagal')
    while (this.running) {
      this.abort = new AbortController()
      try {
        const r = await this.api('getUpdates', { offset: this.offset, timeout: 30, allowed_updates: ['message'] }, this.abort.signal)
        if (!r.ok) {
          this.d.log.warn({ code: r.error_code, err: r.description }, r.error_code === 409 ? 'telegram 409: ada instance lain yang polling dengan token ini' : 'telegram getUpdates gagal')
          await new Promise(s => setTimeout(s, r.error_code === 409 ? 15_000 : 5_000))
          continue
        }
        for (const u of r.result as any[]) {
          this.offset = u.update_id + 1
          void this.handle(u).catch(e => this.d.log.warn({ err: (e as Error).message }, 'telegram handle'))
        }
      } catch (e) {
        if (this.running) {
          this.d.log.warn({ err: (e as Error).message }, 'telegram polling error')
          await new Promise(s => setTimeout(s, 5_000))
        }
      }
    }
  }

  private async handle(u: any) {
    const m = u.message
    if (!m?.chat || m.chat.type !== 'private') return
    const text: string = (m.text ?? '').trim()
    if (!text) return
    const chat: number = m.chat.id
    const from: number = m.from?.id
    const match = /^\/([A-Za-z0-9_]+)(?:@\S+)?(?:\s+([\s\S]*))?$/.exec(text)
    const cmd = match?.[1].toLowerCase()
    if (!this.cfg.adminIds.includes(from)) {
      this.d.log.info({ from }, 'telegram: pesan dari id yang bukan admin')
      return this.send(chat, `Kamu bukan admin bot ini.\nId kamu: ${from}`)
    }
    if (!match || !cmd) return this.send(chat, 'Kirim perintah, contoh /help')
    if (cmd === 'id') return this.send(chat, `Id kamu: ${from}`)
    const arg = (match[2] ?? '').trim()
    const rest = arg ? arg.split(/\s+/) : []
    try {
      await this.run(chat, cmd, rest, arg)
    } catch (e) {
      const msg = (e as Error).message
      await this.send(chat, msg.startsWith('status: ') ? msg.slice(8) : `Gagal: ${msg}`)
    }
  }

  private async run(chat: number, cmd: string, a: string[], arg: string) {
    const { store, announcements, popups, storage, redis } = this.d
    const owners = this.cfg.ownerEmails
    const id = Number(a[0])
    const needId = () => { if (!Number.isInteger(id) || id <= 0) throw new Error('status: id user tidak valid') }
    const notFound = () => this.send(chat, 'User tidak ditemukan')
    const showUser = (u: any) => this.send(chat, u ? userLine(u) : 'User tidak ditemukan')
    switch (cmd) {
      case 'start':
      case 'help':
        return this.send(chat, HELP)
      case 'status': {
        const db = await store.ping().then(() => 'ok', e => `error ${(e as Error).message}`)
        const rd = await redis.ping().then(() => 'ok', () => 'mati')
        const p = await storage.policy().catch(() => null)
        return this.send(chat, `db: ${db}\nredis: ${rd}\nstorage: ${p ? (p as any).level ?? JSON.stringify(p) : '-'}`)
      }
      case 'stats': {
        const s = await store.adminStats()
        return this.send(chat, Object.entries(s).map(([k, v]) => `${k}: ${typeof v === 'object' && v !== null ? JSON.stringify(v) : v}`).join('\n'))
      }
      case 'cari': {
        if (!arg) throw new Error('status: /cari <kata>')
        const r = await store.adminListUsers({ q: arg, limit: 15, offset: 0, ownerEmails: owners })
        return this.send(chat, r.items.length ? `${r.total} hasil\n` + r.items.map(userLine).join('\n') : 'Tidak ada hasil')
      }
      case 'user':
        needId()
        return showUser(await store.adminGetUser(id, owners))
      case 'ban': {
        needId()
        const u = await store.adminModerateUser(id, { banned: true, banReason: a.slice(1).join(' ') || null }, owners)
        return u ? this.send(chat, 'Diblokir\n' + userLine(u)) : notFound()
      }
      case 'unban': {
        needId()
        const u = await store.adminModerateUser(id, { banned: false }, owners)
        return u ? this.send(chat, 'Blokir dibuka\n' + userLine(u)) : notFound()
      }
      case 'mute': {
        needId()
        const days = Number(a[1])
        const hasDays = Number.isFinite(days) && days > 0
        const u = await store.adminModerateUser(id, { muted: true, muteDays: hasDays ? Math.floor(days) : null, muteReason: a.slice(hasDays ? 2 : 1).join(' ') || null }, owners)
        return u ? this.send(chat, `Dibisukan ${hasDays ? Math.floor(days) + ' hari' : 'permanen'}\n` + userLine(u)) : notFound()
      }
      case 'unmute': {
        needId()
        const u = await store.adminModerateUser(id, { muted: false }, owners)
        return u ? this.send(chat, 'Bisu dibuka\n' + userLine(u)) : notFound()
      }
      case 'premium':
      case 'verif': {
        needId()
        const v = onOff(a[1]?.toLowerCase())
        if (v === undefined) throw new Error(`status: /${cmd} <id> on|off`)
        const u = await store.adminModerateUser(id, cmd === 'premium' ? { premium: v } : { verified: v }, owners)
        return u ? this.send(chat, userLine(u)) : notFound()
      }
      case 'xp': {
        needId()
        const m = /^([+\-=]?)(\d+)$/.exec(a[1] ?? '')
        if (!m) throw new Error('status: /xp <id> +N | -N | =N')
        const n = Number(m[2])
        const p = m[1] === '=' || m[1] === '' ? { xp: n } : { delta: m[1] === '-' ? -n : n }
        const u = await store.adminSetXp(id, p, owners)
        return u ? this.send(chat, userLine(u)) : notFound()
      }
      case 'info':
      case 'popup': {
        const [title, ...body] = arg.split('|').map(s => s.trim())
        if (!title) throw new Error(`status: /${cmd} judul | isi`)
        const row = cmd === 'info' ? await announcements.create({ title, body: body.join(' | ') }) : await popups.create({ title, body: body.join(' | ') })
        return this.send(chat, `${cmd === 'info' ? 'Pengumuman' : 'Popup'} dibuat, id ${row.id}`)
      }
      case 'hapusinfo':
      case 'hapuspopup': {
        needId()
        const ok = cmd === 'hapusinfo' ? await announcements.remove(id) : await popups.remove(id)
        return this.send(chat, ok ? 'Dihapus' : 'Tidak ditemukan')
      }
      case 'bersihchat': {
        if (a[0]?.toLowerCase() !== 'ya') return this.send(chat, 'Ini menghapus SEMUA pesan global chat. Kirim /bersihchat ya untuk lanjut.')
        return this.send(chat, `${await store.adminClearChat()} pesan dihapus`)
      }
      case 'backup': {
        if (this.busy) return this.send(chat, 'Backup sedang berjalan')
        this.busy = true
        try {
          await this.send(chat, 'Membuat backup...')
          await this.send(chat, `Selesai: ${await this.pushBackup()}\nBackup sebelumnya sudah dihapus dari chat ini.`)
        } finally {
          this.busy = false
        }
        return
      }
      default:
        return this.send(chat, 'Perintah tidak dikenal. /help')
    }
  }
}
