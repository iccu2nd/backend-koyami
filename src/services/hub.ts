import type { WebSocket } from 'ws'

export type HubEvent =
  | { t: 'dm' | 'read' | 'del'; from: number; id?: number; upTo?: number; msg?: object }
  | { t: 'chat' }
  | { t: 'react'; from: number; id: number; reactions: { emoji: string; count: number; mine: boolean }[] }
  | { t: 'presence'; from: number; online: boolean }
  | { t: 'online'; n: number }

export class Hub {
  private readonly users = new Map<number, Set<WebSocket>>()
  private readonly all = new Set<WebSocket>()
  private guests = 0
  private readonly pendingOff = new Map<number, NodeJS.Timeout>()
  private lastAnnounced = -1
  private announceTimer?: NodeJS.Timeout
  onPresence?: (userId: number, online: boolean) => void

  isOnline(userId: number): boolean {
    return this.users.has(userId)
  }

  onlineCount(): number {
    return this.users.size + this.guests
  }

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
    const hello: HubEvent = { t: 'online', n: this.onlineCount() }
    if (ws.readyState === ws.OPEN) ws.send(JSON.stringify(hello))
    this.scheduleAnnounce()
    let set: Set<WebSocket> | undefined
    if (userId != null) {
      set = this.users.get(userId)
      const grace = this.pendingOff.get(userId)
      if (grace) {
        clearTimeout(grace)
        this.pendingOff.delete(userId)
      }
      const first = !set?.size && !grace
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
        const t = setTimeout(() => {
          this.pendingOff.delete(userId)
          if (set.size) return
          this.users.delete(userId)
          this.onPresence?.(userId, false)
          this.scheduleAnnounce()
        }, 3_000)
        t.unref()
        this.pendingOff.set(userId, t)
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
