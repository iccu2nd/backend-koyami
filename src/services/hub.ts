import type { WebSocket } from 'ws'

/**
 * dm: `msg` = isi pesan lengkap (sudut pandang penerima) supaya app menampilkannya seketika tanpa request tambahan.
 * read: `upTo` = id pesan terakhir milik penerima event yang sudah dibaca, supaya centang biru berubah seketika.
 */
export type HubEvent =
  | { t: 'dm' | 'read' | 'del'; from: number; id?: number; upTo?: number; msg?: object }
  | { t: 'chat' }
  | { t: 'presence'; from: number; online: boolean }
  | { t: 'online'; n: number }

export class Hub {
  private readonly users = new Map<number, Set<WebSocket>>()
  private readonly all = new Set<WebSocket>()
  private guests = 0
  private lastAnnounced = -1
  private announceTimer?: NodeJS.Timeout
  /** Dipanggil saat pengguna jadi online (koneksi pertama) atau offline (koneksi terakhir putus). */
  onPresence?: (userId: number, online: boolean) => void

  /** Pengguna dianggap online selama punya minimal satu koneksi WebSocket terbuka. */
  isOnline(userId: number): boolean {
    return (this.users.get(userId)?.size ?? 0) > 0
  }

  /** Jumlah pengguna online: akun unik + tamu yang tersambung. */
  onlineCount(): number {
    return this.users.size + this.guests
  }

  /** Siarkan jumlah online ke semua koneksi; digabung (maks. sekali per 3 dtk) dan dilewati bila angkanya tidak berubah, supaya server tetap ringan. */
  private scheduleAnnounce(): void {
    if (this.announceTimer) return
    this.announceTimer = setTimeout(() => {
      this.announceTimer = undefined
      const n = this.onlineCount()
      if (n === this.lastAnnounced) return
      this.lastAnnounced = n
      this.broadcast({ t: 'online', n })
    }, 3000)
    this.announceTimer.unref()
  }

  add(userId: number | null, ws: WebSocket): void {
    this.all.add(ws)
    if (userId == null) this.guests++
    // Koneksi baru langsung tahu jumlah online saat ini (tanpa menunggu siaran berikutnya).
    const hello: HubEvent = { t: 'online', n: this.onlineCount() }
    if (ws.readyState === ws.OPEN) ws.send(JSON.stringify(hello))
    this.scheduleAnnounce()
    let set: Set<WebSocket> | undefined
    if (userId != null) {
      set = this.users.get(userId)
      const first = !set?.size
      if (!set) this.users.set(userId, (set = new Set()))
      set.add(ws)
      if (first) this.onPresence?.(userId, true)
    }
    ws.on('close', () => {
      this.all.delete(ws)
      if (userId == null) this.guests = Math.max(0, this.guests - 1)
      this.scheduleAnnounce()
      if (userId == null || !set) return
      set.delete(ws)
      if (!set.size) {
        this.users.delete(userId)
        this.onPresence?.(userId, false)
      }
    })
  }

  emit(userId: number, ev: HubEvent): void {
    this.send(this.users.get(userId), ev)
  }

  broadcast(ev: HubEvent): void {
    this.send(this.all, ev)
  }

  closeAll(): void {
    for (const ws of this.all) ws.close(1001)
  }

  private send(set: Set<WebSocket> | undefined, ev: HubEvent): void {
    if (!set?.size) return
    const msg = JSON.stringify(ev)
    for (const ws of set) if (ws.readyState === ws.OPEN) ws.send(msg)
  }
}
