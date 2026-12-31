import type { FastifyPluginAsync } from 'fastify'
import { USER_CONTENT_CSP } from '../core/security.js'
import { MAX_AVATAR_BYTES, isJpeg } from '../core/util.js'
import { NotFoundError, ValidationError } from '../core/errors.js'
import type { AuthService } from '../services/auth.js'
import type { XpService } from '../services/xp.js'
import type { Hub } from '../services/hub.js'
import { assertBlobAllowed, type StorageGuard } from '../services/storage/policy.js'

const noStore = { 'cache-control': 'no-store' }
const str = (max: number) => ({ type: 'string', maxLength: max }) as const
const limit = (max: number) => ({ rateLimit: { max, timeWindow: '1 minute' } })

export const authRoutes: FastifyPluginAsync<{ auth: AuthService; storage?: StorageGuard; xp?: XpService; hub?: Hub }> = async (app, { auth, storage, xp, hub }) => {
  const reply200 = (reply: { headers: (h: Record<string, string>) => unknown }) => reply.headers(noStore)

  app.get('/auth/config', { schema: { tags: ['auth'], summary: 'Metode login yang aktif (untuk tampilan app)' } }, async (_req, reply) => {
    reply200(reply)
    return { data: { google: auth.googleClientId } }
  })

  app.post(
    '/auth/google',
    { schema: { tags: ['auth'], summary: 'Masuk dengan Google (ID token dari app)', body: { type: 'object', required: ['idToken'], properties: { idToken: str(4096) } } }, config: limit(10) },
    async (req, reply) => {
      reply200(reply)
      return { data: await auth.google((req.body as { idToken: string }).idToken) }
    }
  )

  app.addContentTypeParser('image/jpeg', { parseAs: 'buffer', bodyLimit: MAX_AVATAR_BYTES }, (_req, body, done) => done(null, body))

  app.put('/auth/me/avatar', { schema: { tags: ['auth'], summary: 'Ganti foto profil (body = image/jpeg maks. 300 KB)' }, config: limit(10) }, async (req, reply) => {
    const user = await auth.me(req.headers.authorization)
    const body = req.body
    if (!isJpeg(body)) throw new ValidationError('Foto harus berformat JPEG')
    if (body.length > MAX_AVATAR_BYTES) throw new ValidationError('Foto terlalu besar (maks. 300 KB)')
    await assertBlobAllowed(storage, body.length, MAX_AVATAR_BYTES)
    reply200(reply)
    return { data: await auth.setAvatar(user.id, body) }
  })

  app.delete('/auth/me/avatar', { schema: { tags: ['auth'], summary: 'Hapus foto profil' }, config: limit(10) }, async (req, reply) => {
    const user = await auth.me(req.headers.authorization)
    reply200(reply)
    return { data: await auth.clearAvatar(user.id) }
  })

  app.get(
    '/users/:id/avatar',
    { schema: { tags: ['auth'], summary: 'Foto profil pengguna', params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } } }, config: limit(300) },
    async (req, reply) => {
      const { id } = req.params as { id: number }
      const img = await auth.avatarOf(id)
      if (!img) throw new NotFoundError('Belum ada foto profil')
      if (!img.data.length) throw new NotFoundError('Belum ada foto profil')
      const gif = img.mime === 'image/gif'
      return reply
        .header('content-type', gif ? 'image/gif' : 'image/jpeg')
        .header('content-security-policy', USER_CONTENT_CSP)
        .header('content-disposition', `inline; filename="avatar.${gif ? 'gif' : 'jpg'}"`)
        .header('cache-control', 'public, max-age=31536000, immutable')
        .send(img.data)
    }
  )

  app.get(
    '/users/:id',
    { schema: { tags: ['auth'], summary: 'Profil publik pengguna', params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } } }, config: limit(120) },
    async (req, reply) => {
      // isi profil bergantung pada pelihat: tidak boleh di-cache bersama
      reply.headers({ 'cache-control': 'private, no-cache' })
      const viewer = req.headers.authorization ? await auth.me(req.headers.authorization).then(u => u.id).catch(() => undefined) : undefined
      const { showOnline, ...profile } = await auth.publicProfile((req.params as { id: number }).id, viewer)
      // hanya untuk pengguna yang login, dan menghormati pengaturan "sembunyikan terakhir dilihat"
      const online = !!viewer && !!showOnline && (hub?.isOnline(profile.id) ?? false)
      const topRank = await xp?.topThree().then(m => m.get(profile.id)).catch(() => undefined)
      return { data: { ...profile, online, ...(topRank ? { topRank } : {}) } }
    }
  )

  app.put(
    '/users/:id/like',
    { schema: { tags: ['auth'], summary: 'Suka / batal suka profil — wajib login', params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } }, body: { type: 'object', required: ['on'], properties: { on: { type: 'boolean' } } } }, config: limit(30) },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      await auth.setProfileLike((req.params as { id: number }).id, user.id, (req.body as { on: boolean }).on)
      reply200(reply)
      return { data: { ok: true } }
    }
  )

  app.patch(
    '/auth/me',
    {
      schema: {
        tags: ['auth'],
        summary: 'Ubah nama tampilan, bio, dan pengaturan privasi (verifiedHidden, readingHidden, favoritesHidden, lastSeenHidden), dan gender (male/female, kosong = hapus)',
        body: { type: 'object', properties: { displayName: { type: ['string', 'null'], maxLength: 200 }, bio: { type: ['string', 'null'], maxLength: 600 }, verifiedHidden: { type: 'boolean' }, readingHidden: { type: 'boolean' }, favoritesHidden: { type: 'boolean' }, commentsHidden: { type: 'boolean' }, lastSeenHidden: { type: 'boolean' }, profileVisibility: { type: 'string', maxLength: 10 }, gender: { type: ['string', 'null'], maxLength: 10 } } }
      },
      config: limit(40)
    },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
        const b = (req.body ?? {}) as { displayName?: string | null; bio?: string | null; verifiedHidden?: boolean; readingHidden?: boolean; favoritesHidden?: boolean; commentsHidden?: boolean; lastSeenHidden?: boolean; profileVisibility?: string; gender?: string | null }
      reply200(reply)
      return { data: await auth.updateProfile(user.id, { ...b, username: undefined } as typeof b) }
    }
  )

  app.delete(
    '/auth/me',
    {
      schema: {
        tags: ['auth'],
        summary: 'Hapus akun permanen (wajib `confirm=HAPUS`)',
        querystring: { type: 'object', required: ['confirm'], properties: { confirm: { type: 'string', maxLength: 20 } } }
      },
      config: limit(3)
    },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      if ((req.query as { confirm: string }).confirm !== 'HAPUS') throw new ValidationError('Ketik HAPUS untuk mengonfirmasi')
      await auth.deleteAccount(user.id)
      xp?.invalidate()
      reply200(reply)
      return { data: { ok: true } }
    }
  )

  app.get('/auth/me', { schema: { tags: ['auth'], summary: 'Akun yang sedang masuk (Bearer token)' }, config: limit(60) }, async (req, reply) => {
    reply200(reply)
    return { data: await auth.me(req.headers.authorization) }
  })
}
