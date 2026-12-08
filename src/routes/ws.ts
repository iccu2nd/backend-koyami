import type { FastifyPluginAsync } from 'fastify'
import type { AuthService } from '../services/auth.js'
import type { FriendService } from '../services/friends.js'
import type { GameService } from '../services/games.js'
import type { Hub } from '../services/hub.js'

export const wsRoutes: FastifyPluginAsync<{ auth: AuthService; hub: Hub; friends: FriendService; games: GameService }> = async (app, { auth, hub, friends, games }) => {
  app.get('/ws', { websocket: true, schema: { hide: true } }, async (socket, req) => {
    const token = (req.query as { token?: string }).token
    let id: number | null = null
    if (token) {
      try {
        id = (await auth.me(`Bearer ${token}`)).id
      } catch {
        socket.close(4401, 'unauthorized')
        return
      }
    }
    hub.add(id, socket)
    // Pesan dari app: {t:'read', peer, upTo} = pesan dari `peer` sudah tampil di layar -> tandai dibaca & beri tahu pengirim seketika.
    if (id != null) {
      socket.on('message', (raw: Buffer | ArrayBuffer | Buffer[]) => {
        const text = Array.isArray(raw) ? Buffer.concat(raw).toString() : Buffer.from(raw as ArrayBuffer).toString()
        if (text.length > 200) return
        try {
          const m = JSON.parse(text) as { t?: string; peer?: unknown; upTo?: unknown; [k: string]: unknown }
          if (m.t === 'game') void games.handle(id as number, m)
          if (m.t === 'read') void friends.markRead(id as number, Number(m.peer), Number(m.upTo))
        } catch {
          /* abaikan */
        }
      })
    }
    const timer = setInterval(() => socket.ping(), 30_000)
    socket.on('close', () => {
      clearInterval(timer)
      if (id != null) games.leaveQueue(id)
    })
    socket.on('error', () => socket.close())
  })
}
