import type { FastifyPluginAsync } from 'fastify'
import type { PopupRepo } from '../services/popups.js'
import { envelope } from './schemas.js'

const item = {
  type: 'object',
  properties: {
    id: { type: 'integer' },
    title: { type: 'string' },
    body: { type: 'string' },
    imageUrl: { type: 'string', nullable: true },
    buttonText: { type: 'string', nullable: true },
    buttonUrl: { type: 'string', nullable: true },
    repeat: { type: 'boolean' },
    createdAt: { type: 'integer' },
    expiresAt: { type: 'integer', nullable: true }
  }
} as const

export const popupRoutes: FastifyPluginAsync<{ repo: PopupRepo }> = async (app, { repo }) => {
  app.get(
    '/popups',
    {
      schema: {
        tags: ['catalog'],
        summary: 'Popup saat aplikasi dibuka',
        description: 'Popup aktif (terbaru dulu, maks. 5). Aplikasi menampilkannya satu per satu dan mengingat yang sudah ditutup.',
        response: { 200: envelope({ type: 'array', items: item }) }
      }
    },
    async (_req, reply) => reply.headers({ 'cache-control': 'public, max-age=30' }).send({ data: await repo.active(5) })
  )
}
