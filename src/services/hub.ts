import type { WebSocket } from 'ws'

export type HubEvent = { t: 'dm' | 'read' | 'del'; from: number; id?: number } | { t: 'chat' } | { t: 'presence'; from: number; online: boolean }

export class Hub {
  private readonly users = new Map<number, Set<WebSocket>>()
  private readonly all = new Set<WebSocket>()
  /** Dipanggil saat pengguna jadi online (koneksi pertama) atau offline (koneksi terakhir putus). */
  onPresence?: (userId: number, online: boolean) => void

  /** Pengguna dianggap online selama punya minimal satu koneksi WebSocket terbuka. */
  isOnline(userId: number): boolean {
    return (this.users.get(userId)?.size ?? 0) > 0
  }

  add(userId: number | null, ws: WebSocket): void {
    this.all.add(ws)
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
