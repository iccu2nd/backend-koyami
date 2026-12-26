import type { FastifyPluginAsync } from 'fastify'
import type { ScraperService } from '../services/scraper.js'

const ID = /^[a-z]+:[^\s/?#]{1,250}$/

const esc = (s: string) => s.replace(/[&<>"']/g, c => `&#${c.charCodeAt(0)};`)

export function sharePage(id: string, title: string, cover: string): string {
  const app = `koyami://series/${encodeURIComponent(id)}`
  const image = /^https?:\/\//.test(cover) ? cover : ''
  return `<!doctype html>
<html lang="id">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(title)} · Koyami</title>
<meta property="og:title" content="${esc(title)}">
<meta property="og:description" content="Baca di Koyami">
${image ? `<meta property="og:image" content="${esc(image)}">` : ''}
<style>
body{margin:0;min-height:100vh;display:grid;place-items:center;background:#0b0b0d;color:#fff;font-family:system-ui,sans-serif;text-align:center}
main{padding:24px;max-width:320px}
img{width:180px;border-radius:14px}
h1{font-size:20px}
a{display:inline-block;background:#fff;color:#000;border-radius:999px;padding:14px 28px;text-decoration:none;font-weight:600}
</style>
</head>
<body>
<main>
${image ? `<img src="${esc(image)}" alt="">` : ''}
<h1>${esc(title)}</h1>
<a href="${esc(app)}">Buka di Koyami</a>
</main>
</body>
</html>`
}

export const shareRoutes: FastifyPluginAsync<{ svc: ScraperService }> = async (app, { svc }) => {
  app.get<{ Params: { id: string } }>('/s/:id', { schema: { hide: true }, config: { rateLimit: { max: 60, timeWindow: '1 minute' } } }, async (req, reply) => {
    const { id } = req.params
    const found = ID.test(id) ? await svc.detail(id).catch(() => null) : null
    void reply.type('text/html; charset=utf-8')
    if (!found) return reply.code(404).header('cache-control', 'no-store').send(sharePage(id, 'Komik tidak ditemukan', ''))
    void reply.header('cache-control', 'public, max-age=300')
    return reply.send(sharePage(id, found.data.title, found.data.cover))
  })
}
