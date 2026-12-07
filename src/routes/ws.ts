import type { FastifyPluginAsync } from 'fastify'
import type { AuthService } from '../services/auth.js'
import type { Hub } from '../services/hub.js'

export const wsRoutes: FastifyPluginAsync<{ auth: AuthService; hub: Hub }> = async (app, { auth, hub }) => {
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
    const timer = setInterval(() => socket.ping(), 30_000)
    socket.on('close', () => clearInterval(timer))
    socket.on('error', () => socket.close())
  })
}
