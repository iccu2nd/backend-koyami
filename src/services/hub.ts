import type { WebSocket } from 'ws'

export type HubEvent = { t: 'dm' | 'read' | 'del'; from: number; id?: number } | { t: 'chat' }

export class Hub {
  private readonly users = new Map<number, Set<WebSocket>>()
  private readonly all = new Set<WebSocket>()

  add(userId: number | null, ws: WebSocket): void {
    this.all.add(ws)
    let set: Set<WebSocket> | undefined
    if (userId != null) {
      set = this.users.get(userId)
      if (!set) this.users.set(userId, (set = new Set()))
      set.add(ws)
    }
    ws.on('close', () => {
      this.all.delete(ws)
      if (userId == null || !set) return
      set.delete(ws)
      if (!set.size) this.users.delete(userId)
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
