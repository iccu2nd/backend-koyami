import type { FastifyPluginAsync } from 'fastify'
import type { AuthService } from '../services/auth.js'
import type { DownloadQuotaService } from '../services/downloadQuota.js'

const limit = (max: number) => ({ rateLimit: { max, timeWindow: '1 minute' } })
const body = { type: 'object', required: ['refs'], additionalProperties: false, properties: { refs: { type: 'array', minItems: 1, maxItems: 300, items: { type: 'string', minLength: 1, maxLength: 330 } } } }

export const downloadRoutes: FastifyPluginAsync<{ auth: AuthService; quota: DownloadQuotaService }> = async (app, { auth, quota }) => {
  app.get('/downloads/quota', {
    config: limit(60),
    schema: { tags: ['downloads'], summary: 'Sisa kuota unduhan chapter periode ini. `limit` = null bila tanpa batas (Koyami Plus). `resetAt` = epoch ms reset berikutnya (WIB).' }
  }, async (req, reply) => {
    const me = await auth.me(req.headers.authorization)
    void reply.header('cache-control', 'private, no-store')
    return { data: await quota.get(me.id, me.premium) }
  })

  app.post<{ Body: { refs: string[] } }>('/downloads/reserve', {
    config: limit(30),
    schema: { tags: ['downloads'], summary: 'Pakai kuota untuk chapter yang akan diunduh. Chapter yang sudah dihitung di periode ini tidak dihitung dua kali. `allowed` boleh diunduh, `denied` ditolak karena kuota habis.', body }
  }, async (req, reply) => {
    const me = await auth.me(req.headers.authorization)
    void reply.header('cache-control', 'no-store')
    return { data: await quota.reserve(me.id, me.premium, req.body.refs) }
  })

  app.post<{ Body: { refs: string[] } }>('/downloads/refund', {
    config: limit(60),
    schema: { tags: ['downloads'], summary: 'Kembalikan kuota chapter yang gagal atau dibatalkan sebelum selesai diunduh.', body }
  }, async (req, reply) => {
    const me = await auth.me(req.headers.authorization)
    void reply.header('cache-control', 'no-store')
    return { data: await quota.refund(me.id, me.premium, req.body.refs) }
  })
}
