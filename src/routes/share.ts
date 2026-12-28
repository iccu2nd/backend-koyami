import type { FastifyPluginAsync } from 'fastify'

const SITE = 'https://koyami.web.id'

export const shareUrl = (id: string) => `${SITE}/s/${encodeURIComponent(id)}`
export const profileUrl = (id: number) => `${SITE}/u/${id}`

// Backend hanya API. Tautan /s/<id> dari APK lama diteruskan ke website.
export const shareRoutes: FastifyPluginAsync = async app => {
  app.get('/', { schema: { hide: true } }, async () => ({ data: { name: 'Koyami API', status: 'ok' } }))
  app.get<{ Params: { id: string } }>('/s/:id', { schema: { hide: true } }, async (req, reply) => reply.redirect(shareUrl(req.params.id), 302))
  app.get<{ Params: { id: number } }>(
    '/u/:id',
    { schema: { hide: true, params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } } } },
    async (req, reply) => reply.redirect(profileUrl(req.params.id), 302)
  )
}
