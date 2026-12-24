import type { FastifyPluginAsync } from 'fastify'
import type { AuthService } from '../services/auth.js'
import type { LibraryService } from '../services/library.js'
import type { ReadingService } from '../services/reading.js'
import type { XpService } from '../services/xp.js'
import type { DownloadQuotaService } from '../services/downloadQuota.js'

// ===== library =====
export const libraryRoutes: FastifyPluginAsync<{ auth: AuthService; library: LibraryService }> = async (app, { auth, library }) => {
  app.post(
    '/library/sync',
    {
      schema: {
        tags: ['reading'],
        summary: 'Sinkronkan pustaka (bookmark + chapter dibaca) lintas perangkat — wajib login',
        description:
          'Kirim perubahan lokal di `entries` (maks. 200) dan `since` (kursor `now` dari sinkronisasi sebelumnya, 0 untuk semua). Balasan: entri yang berubah sejak `since`. Bila `hasMore`, ulangi dengan `since` = `now` dan `entries` kosong. Penggabungan: bookmark mengikuti perubahan terbaru, chapter dibaca digabung.',
        body: {
          type: 'object',
          properties: {
            since: { type: 'integer', minimum: 0, default: 0 },
            entries: { type: 'array', maxItems: 200, items: { type: 'object' }, default: [] }
          }
        }
      },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      const b = req.body as { since?: number; entries?: unknown[] }
      void reply.header('cache-control', 'no-store')
      return { data: await library.sync(user.id, b.since ?? 0, b.entries ?? []) }
    }
  )

  const nameBody = { type: 'object', required: ['name'], properties: { name: { type: 'string', maxLength: 60 } } }
  const idParams = { type: 'object', required: ['id'], properties: { id: { type: 'string', maxLength: 40 } } }
  const rate = { rateLimit: { max: 60, timeWindow: '1 minute' } }

  app.post(
    '/library/folders',
    { schema: { tags: ['reading'], summary: 'Buat folder bookmark (maks. 30, nama unik) — wajib login', body: nameBody }, config: rate },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'no-store')
      return { data: await library.createFolder(user.id, (req.body as { name: string }).name) }
    }
  )

  app.patch(
    '/library/folders/:id',
    { schema: { tags: ['reading'], summary: 'Ubah nama folder bookmark — wajib login', params: idParams, body: nameBody }, config: rate },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'no-store')
      return { data: await library.renameFolder(user.id, (req.params as { id: string }).id, (req.body as { name: string }).name) }
    }
  )

  app.delete(
    '/library/folders/:id',
    {
      schema: {
        tags: ['reading'],
        summary: 'Hapus folder bookmark — wajib login',
        description: 'Komik di dalam folder tidak ikut terhapus; bookmark-nya kembali ke "Tanpa Folder".',
        params: idParams
      },
      config: rate
    },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'no-store')
      return { data: await library.deleteFolder(user.id, (req.params as { id: string }).id) }
    }
  )
}

// ===== reading =====
const limit = (max: number) => ({ rateLimit: { max, timeWindow: '1 minute' } })

export const readingRoutes: FastifyPluginAsync<{ auth: AuthService; reading: ReadingService }> = async (app, { auth, reading }) => {
  app.put(
    '/reading',
    {
      schema: {
        tags: ['reading'],
        summary: 'Laporkan chapter terakhir yang dibaca sebuah seri (ditimpa) — wajib login',
        description: 'Satu baris per seri. Judul/cover yang tampil di profil diambil dari katalog server; `title` hanya cadangan.',
        body: {
          type: 'object',
          required: ['seriesId', 'chapterId', 'chapterNumber'],
          properties: {
            seriesId: { type: 'string', maxLength: 330 },
            chapterId: { type: 'string', maxLength: 330 },
            chapterNumber: { type: 'string', maxLength: 60 },
            chaptersRead: { type: 'integer', minimum: 0, maximum: 1_000_000 },
            title: { type: 'string', maxLength: 400 }
          }
        }
      },
      config: limit(120)
    },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      await reading.report(user.id, req.body as Record<string, unknown>)
      void reply.header('cache-control', 'no-store')
      return { data: { ok: true } }
    }
  )

  app.get(
    '/users/:id/reading',
    {
      schema: {
        tags: ['reading'],
        summary: 'Komik yang dibaca seorang pengguna (publik, terbaru dulu)',
        description: 'Tiap item memuat chapter terakhir dan jumlah chapter dibaca. Paginasi: kirim `before` = `readAt` item terakhir yang sudah dimuat.',
        params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } },
        querystring: { type: 'object', properties: { limit: { type: 'integer', minimum: 1, maximum: 50, default: 30 }, before: { type: 'integer', minimum: 1 }, asPublic: { type: 'boolean' } } }
      },
      config: limit(90)
    },
    async (req, reply) => {
      const q = req.query as { limit?: number; before?: number; asPublic?: boolean }
      void reply.header('cache-control', 'no-store')
      const id = (req.params as { id: number }).id
      // asPublic = pratinjau profil: perlakukan pemilik seperti pengunjung (daftar yang disembunyikan tetap kosong)
      const viewer = req.headers.authorization ? await auth.me(req.headers.authorization).then(u => u.id).catch(() => undefined) : undefined
      const own = !q.asPublic && viewer === id
      if (!(await auth.canView(id, q.asPublic ? undefined : viewer))) return { data: { items: [], hasMore: false } }
      return { data: await reading.list(id, q.limit ?? 30, q.before, own) }
    }
  )
  app.put(
    '/favorites',
    {
      schema: { tags: ['reading'], summary: 'Tambah/hapus favorit — wajib login', body: { type: 'object', required: ['seriesId', 'on'], properties: { seriesId: { type: 'string', maxLength: 330 }, on: { type: 'boolean' } } } },
      config: limit(60)
    },
    async (req, reply) => {
      const user = await auth.me(req.headers.authorization)
      const b = req.body as { seriesId: string; on: boolean }
      await reading.setFavorite(user.id, b.seriesId, b.on)
      void reply.header('cache-control', 'no-store')
      return { data: { ok: true } }
    }
  )
  app.get('/favorites', { schema: { tags: ['reading'], summary: 'Favorit milik akun — wajib login' }, config: limit(90) }, async (req, reply) => {
    const user = await auth.me(req.headers.authorization)
    void reply.header('cache-control', 'no-store')
    return { data: await reading.favorites(user.id, true) }
  })
  app.get(
    '/users/:id/favorites',
    { schema: { tags: ['reading'], summary: 'Favorit seorang pengguna (publik)', params: { type: 'object', properties: { id: { type: 'integer', minimum: 1 } } } }, config: limit(90) },
    async (req, reply) => {
      void reply.header('cache-control', 'no-store')
      const id = (req.params as { id: number }).id
      const viewer = req.headers.authorization ? await auth.me(req.headers.authorization).then(u => u.id).catch(() => undefined) : undefined
      if (!(await auth.canView(id, viewer))) return { data: { items: [], hasMore: false } }
      return { data: await reading.favorites(id) }
    }
  )
}

// ===== xp =====
export const xpRoutes: FastifyPluginAsync<{ auth: AuthService; xp: XpService }> = async (app, { auth, xp }) => {
  app.post(
    '/xp/event',
    {
      schema: {
        tags: ['auth'],
        summary: 'Laporkan aktivitas untuk XP/Coins (read = mulai baca chapter, readdone = chapter selesai dibaca, bookmark = seri, daily = buka app)',
        description: 'Tiap chapter/seri hanya dihitung sekali dan ada batas harian per jenis. Komentar & like dihitung server sendiri. Respons memuat `streak` membaca terbaru; `read` menaikkan streak hari ini walau XP-nya 0. `readdone` hanya memberi Coins chapter (acak 3–5, sekali per chapter, tanpa batas harian) dan baru dihitung bila `read` untuk chapter yang sama sudah dilaporkan beberapa detik sebelumnya; app hanya mengirimnya bila chapter digulir manual dan halamannya benar-benar dilihat. `coins` = Coins yang didapat dari laporan ini (buka harian, hari baca pertama, bonus streak, chapter selesai; 0 bila tidak ada). `user` = data akun terbaru.',
        body: { type: 'object', required: ['type'], properties: { type: { type: 'string', maxLength: 20 }, ref: { type: ['string', 'null'], maxLength: 330 } } }
      },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      const b = req.body as { type: string; ref?: string | null }
      const { gained, coins } = await xp.reportFull(me.id, b.type, b.ref)
      void reply.header('cache-control', 'no-store')
      const streak = await xp.streak(me.id)
      const user = gained || coins ? await auth.me(req.headers.authorization) : me
      return { data: { gained, coins, user, streak } }
    }
  )

  app.get(
    '/xp/streak',
    {
      schema: {
        tags: ['auth'],
        summary: 'Streak membaca (hari berturut-turut membaca minimal satu chapter, hari WIB)',
        description: '`current` tetap dihitung bila kemarin membaca dan hari ini belum (`readToday` = false); putus bila kemarin pun tidak membaca.'
      },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization)
      void reply.header('cache-control', 'private, no-store')
      return { data: await xp.streak(me.id) }
    }
  )

  app.get(
    '/xp/leaderboard',
    {
      schema: {
        tags: ['auth'],
        summary: 'Papan peringkat: XP season 60 hari (default) atau level / total XP sepanjang waktu (`scope=all`)',
        description:
          'Diurutkan dari XP terbanyak yang dikumpulkan pada season berjalan (`season` = nomornya, 60 hari per season). Bila request membawa token login, `me` berisi posisi peminta (juga bila di luar `limit`). `resetAt` = kapan papan di-reset. Tiap entri memuat `level` dan `xp` (total). `scope=all` mengurutkan berdasarkan total XP (level) sepanjang waktu, tanpa reset (`resetAt` = 0).',
        querystring: {
          type: 'object',
          properties: { limit: { type: 'integer', minimum: 1, maximum: 100, default: 50 }, scope: { type: 'string', enum: ['season', 'all'], default: 'season' } }
        }
      },
      config: { rateLimit: { max: 60, timeWindow: '1 minute' } }
    },
    async (req, reply) => {
      const me = await auth.me(req.headers.authorization).catch(() => null)
      const { limit = 50, scope = 'season' } = req.query as { limit?: number; scope?: 'season' | 'all' }
      void reply.header('cache-control', 'private, no-store')
      return { data: await xp.leaderboard(me ? me.id : null, limit, Date.now(), scope) }
    }
  )
}

// ===== downloads =====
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
