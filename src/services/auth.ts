import { randomBytes } from 'node:crypto'
import type { Pool } from 'pg'
import type { Config } from '../config.js'
import { MAX_AVATAR_BYTES, isJpeg } from '../core/util.js'
import { levelFor, streakOf, type Streak } from '../core/xp.js'
import { isChampFrame, isPremiumSql } from '../core/premium.js'
import { USERNAME_MSG, USERNAME_RE, formatCooldown, signToken, slugUsername, verifyToken } from '../core/auth.js'
import { AppError, ConflictError, NotConfiguredError, NotFoundError, UnauthorizedError, ValidationError } from '../core/errors.js'

export interface AuthUser {
  id: number
  username: string
  /** nama tampilan bebas; '' = belum diisi (app memakai username) */
  displayName: string
  /** bio singkat (maks. 150 karakter); '' = belum diisi */
  bio: string
  /** sisa detik cooldown ganti username saat respons dibuat (0 = boleh ganti sekarang) */
  usernameCooldownSec: number
  /** total XP, level, XP terkumpul di level ini, dan XP yang dibutuhkan untuk naik */
  xp: number
  level: number
  levelXp: number
  levelNeed: number
  /** versi foto profil (0 = belum ada); dipakai app untuk URL /users/:id/avatar?v= */
  avatarV: number
  /** centang biru (ditetapkan server, mis. akun owner) */
  verified: boolean
  /** true jika email akun ada di OWNER_EMAILS (panel admin) */
  isOwner: boolean
  /** Premium Member aktif: langganan berbayar belum habis, atau diberikan owner lewat panel admin */
  premium: boolean
  /** langganan berakhir kapan (epoch ms); 0 = tidak ada langganan berbayar (mis. Premium pemberian owner = permanen) */
  premiumUntil: number
  /** tampilan profil Premium (kosong/0 = bawaan; hanya terisi selama Premium aktif, kecuali yang dibeli di Shop / frame juara) */
  theme: string
  frame: string
  card: string
  memberNo: number
  /** saldo Coins (alat bayar di Shop) */
  coins: number
  /** frame/tema yang dibeli di Shop: `frame:<id>` / `theme:<id>` (boleh dipakai tanpa Premium) */
  ownedStyles: string[]
  /** pengguna menyembunyikan centang verified-nya dari tampilan publik (`verified` tetap status asli) */
  verifiedHidden: boolean
  /** pengguna menyembunyikan daftar "Sedang dibaca" dari profil publik */
  readingHidden: boolean
  favoritesHidden: boolean
  lastSeenHidden: boolean
  /** dibisukan sampai kapan (epoch ms); 0 = tidak dibisukan. Selama dibisukan tidak bisa berkomentar. */
  mutedUntil: number
  /** alasan bisu dari owner ('' bila tidak ada) */
  muteReason: string
}
/** Profil yang boleh dilihat siapa saja (tanpa email/data akun). */
interface PublicProfile {
  id: number
  username: string
  displayName: string
  bio: string
  avatarV: number
  xp: number
  level: number
  /** kapan akun dibuat (epoch ms) */
  joinedAt: number
  commentCount: number
  verified: boolean
  /** true bila email ada di OWNER_EMAILS — label Owner Koyami di app */
  isOwner: boolean
  /** Premium Member */
  premium: boolean
  /** tampilan profil Premium (hanya terisi selama Premium aktif) */
  theme: string
  frame: string
  card: string
  memberNo: number
  /** pemilik menyembunyikan daftar "Sedang dibaca" */
  readingHidden: boolean
  favoritesHidden: boolean
  /** streak membaca; null bila pemilik menyembunyikan aktivitas bacanya */
  streak: Streak | null
}
interface AuthResult {
  token: string
  user: AuthUser
}
type Log = { warn: (o: object, m?: string) => void; error: (o: object, m?: string) => void }

/** Username hanya boleh diganti sekali per 7 hari. */
const USERNAME_COOLDOWN_DAYS = 7
const COLS = `id, username, email, display_name AS "displayName", bio, xp, coins, owned_styles AS "ownedStyles", verified, ${isPremiumSql()} AS premium, CASE WHEN premium_until IS NOT NULL AND premium_until > now() THEN (EXTRACT(EPOCH FROM premium_until) * 1000)::bigint ELSE 0 END AS "premiumUntil", theme, frame, card, member_no AS "memberNo", verified_hidden AS "verifiedHidden", reading_hidden AS "readingHidden", favorites_hidden AS "favoritesHidden", last_seen_hidden AS "lastSeenHidden", CASE WHEN avatar IS NULL THEN 0 ELSE avatar_v END AS "avatarV", COALESCE(GREATEST(0, CEIL(EXTRACT(EPOCH FROM (username_changed_at + interval '${USERNAME_COOLDOWN_DAYS} days' - now()))))::int, 0) AS "usernameCooldownSec", banned_at AS "bannedAt", ban_reason AS "banReason", muted_until AS "mutedUntil", mute_reason AS "muteReason", token_version AS "tokenVersion"`

type Row = { id: number; username: string; displayName?: string | null; bio?: string | null; xp?: number; coins?: number | string | null; ownedStyles?: string[] | null; verified?: boolean; premium?: boolean; premiumUntil?: number | string | null; theme?: string | null; frame?: string | null; card?: string | null; memberNo?: number | null; verifiedHidden?: boolean; readingHidden?: boolean; favoritesHidden?: boolean; lastSeenHidden?: boolean; avatarV?: number; usernameCooldownSec?: number | string | null; email?: string | null; bannedAt?: Date | string | null; banReason?: string | null; mutedUntil?: Date | string | null; muteReason?: string | null; tokenVersion?: number | null }
/** Waktu bisu (epoch ms) bila masih berlaku, selain itu 0. */
const mutedUntilMs = (v: Date | string | null | undefined, now = Date.now()): number => {
  const t = v ? new Date(v).getTime() : 0
  return t > now ? t : 0
}

/**
 * Tema & frame tampil selama Premium aktif (datanya tetap tersimpan, aktif lagi saat diperpanjang), atau bila dibeli di Shop (`ownedStyles`,
 * permanen); frame juara season tetap tampil.
 */
const profileStyle = (r: { premium?: boolean; theme?: string | null; frame?: string | null; card?: string | null; ownedStyles?: string[] | null }) => {
  const on = r.premium === true
  const owned = r.ownedStyles ?? []
  const theme = r.theme ?? ''
  const frame = r.frame ?? ''
  const card = r.card ?? ''
  return {
    card: card !== '' && owned.includes(`card:${card}`) ? card : '',
    theme: on || (theme !== '' && owned.includes(`theme:${theme}`)) ? theme : '',
    frame: on || isChampFrame(frame) || (frame !== '' && owned.includes(`frame:${frame}`)) ? frame : ''
  }
}

const toUser = (r: Row, ownerEmails: string[] = []): AuthUser => {
  const xp = Number(r.xp ?? 0)
  const lv = levelFor(xp)
  const email = (r.email ?? '').toLowerCase()
  const isOwner = !!email && ownerEmails.includes(email)
  return {
  id: r.id,
  username: r.username,
  displayName: r.displayName ?? '',
  bio: r.bio ?? '',
  avatarV: Number(r.avatarV ?? 0),
  verified: r.verified === true || isOwner,
  isOwner,
  premium: r.premium === true,
  premiumUntil: Number(r.premiumUntil ?? 0),
  ...profileStyle(r),
  memberNo: Number(r.memberNo ?? 0),
  coins: Number(r.coins ?? 0),
  ownedStyles: r.ownedStyles ?? [],
  verifiedHidden: r.verifiedHidden === true,
  readingHidden: r.readingHidden === true,
  favoritesHidden: r.favoritesHidden === true,
  lastSeenHidden: r.lastSeenHidden === true,
  mutedUntil: mutedUntilMs(r.mutedUntil),
  muteReason: r.muteReason ?? '',
  usernameCooldownSec: Number(r.usernameCooldownSec ?? 0),
  xp,
  level: lv.level,
  levelXp: lv.into,
  levelNeed: lv.need
  }
}

/** Akun: hanya masuk dengan Google (ID token). Token = JWT HS256. */
const USER_ROW_TTL_MS = 3_000
const USER_ROW_MAX = 5_000
const AVATAR_TTL_MS = 300_000
const AVATAR_CACHE_BYTES = 30_000_000

export class AuthService {
  private readonly secret: string
  private readonly avatarCache = new Map<number, { data: Buffer; mime: string; at: number }>()
  private avatarCacheBytes = 0
  private readonly userRows = new Map<number, { row: Row; at: number }>()
  private readonly userPending = new Map<number, Promise<Row | undefined>>()
  private forgetRow = (id: number) => void this.userRows.delete(id)
  private userRow(id: number): Promise<Row | undefined> {
    const hit = this.userRows.get(id)
    if (hit && Date.now() - hit.at < USER_ROW_TTL_MS) return Promise.resolve(hit.row)
    const live = this.userPending.get(id)
    if (live) return live
    const p = this.pool
      .query('SELECT ' + COLS + ' FROM users WHERE id = $1', [id])
      .then(({ rows }: { rows: Row[] }) => {
        const row = rows[0]
        if (!row) {
          this.userRows.delete(id)
          return undefined
        }
        this.userRows.set(id, { row, at: Date.now() })
        if (this.userRows.size > USER_ROW_MAX) this.userRows.delete(this.userRows.keys().next().value as number)
        return row
      })
      .finally(() => this.userPending.delete(id))
    this.userPending.set(id, p)
    return p
  }
  private dropAvatar = (id: number) => {
    const e = this.avatarCache.get(id)
    if (!e) return
    this.avatarCacheBytes -= e.data.length
    this.avatarCache.delete(id)
  }

  constructor(
    private readonly pool: Pool,
    private readonly cfg: Config['auth'],
    private readonly log: Log,
    private readonly http: typeof fetch = fetch
  ) {
    if (!cfg.jwtSecret) {
      this.log.warn({}, 'JWT_SECRET kosong: memakai secret acak (token hilang saat restart). Isi JWT_SECRET di produksi!')
    }
    this.secret = cfg.jwtSecret || randomBytes(32).toString('hex')
  }

  get googleClientId() {
    return this.cfg.googleClientId || null
  }

  /** 403 BANNED bila akun diblokir owner (akun owner sendiri tidak bisa diblokir). */
  private assertNotBanned(r: Row) {
    if (r.bannedAt && !this.cfg.ownerEmails.includes((r.email ?? '').toLowerCase())) {
      throw new AppError(403, 'BANNED', `Akun diblokir${r.banReason ? `: ${r.banReason}` : ''}`)
    }
  }

  private issue(u: Row): AuthResult {
    this.assertNotBanned(u)
    return { token: signToken(u.id, this.secret, this.cfg.tokenTtlSec, Date.now(), u.tokenVersion ?? 0), user: toUser(u, this.cfg.ownerEmails) }
  }

  /** Id pengguna dari token (tanpa query DB); null bila tidak ada/tidak valid. Untuk endpoint publik yang menyesuaikan tampilan per pengguna. */
  viewerId(authorization: string | undefined): number | null {
    const m = /^Bearer (.+)$/.exec(authorization ?? '')
    return (m ? verifyToken(m[1], this.secret) : null)?.sub ?? null
  }

  /** Akun dari header `Authorization: Bearer <token>`; 401 bila token salah/kedaluwarsa. */
  async me(authorization: string | undefined): Promise<AuthUser> {
    const m = /^Bearer (.+)$/.exec(authorization ?? '')
    const claims = m ? verifyToken(m[1], this.secret) : null
    if (!claims) throw new UnauthorizedError('Sesi tidak valid, silakan masuk lagi')
    const row = await this.userRow(claims.sub)
    if (!row) throw new UnauthorizedError('Akun tidak ditemukan')
    if ((row.tokenVersion ?? 0) !== claims.tv) throw new UnauthorizedError('Sesi sudah dicabut, silakan masuk lagi')
    this.assertNotBanned(row)
    return toUser(row, this.cfg.ownerEmails)
  }

  /** Sama seperti me(), tapi 403 jika bukan owner (email di OWNER_EMAILS). */
  async requireOwner(authorization: string | undefined): Promise<AuthUser> {
    const u = await this.me(authorization)
    if (!u.isOwner) throw new AppError(403, 'FORBIDDEN', 'Hanya owner yang boleh mengakses panel admin')
    return u
  }

  // ------------------------------------------------------------------ profil: nama & username

  /**
   * Ubah nama tampilan dan/atau username. Nama bebas (maks. 30 karakter, kosong = hapus).
   * Username hanya boleh diganti bila sudah lewat 7 hari sejak penggantian terakhir (dicek atomik di SQL).
   */
  async updateProfile(userId: number, patch: { displayName?: string | null; username?: string | null; bio?: string | null; verifiedHidden?: boolean; readingHidden?: boolean; favoritesHidden?: boolean; lastSeenHidden?: boolean }): Promise<AuthUser> {
    const setHideSeen = typeof patch.lastSeenHidden === 'boolean'
    const hideSeen = patch.lastSeenHidden === true
    const setHideFav = typeof patch.favoritesHidden === 'boolean'
    const hideFav = patch.favoritesHidden === true
    const setHideRead = typeof patch.readingHidden === 'boolean'
    const hideRead = patch.readingHidden === true
    const setHide = typeof patch.verifiedHidden === 'boolean'
    const hide = patch.verifiedHidden === true
    let setName = false
    let name: string | null = null
    if (patch.displayName != null) {
      name = String(patch.displayName).replace(/\s+/g, ' ').trim()
      // eslint-disable-next-line no-control-regex
      if (/[\u0000-\u001f\u007f]/.test(name)) throw new ValidationError('Nama mengandung karakter tidak valid')
      if ([...name].length > 30) throw new ValidationError('Nama maksimal 30 karakter')
      setName = true
      name = name || null
    }
    let setBio = false
    let bio: string | null = null
    if (patch.bio != null) {
      // baris baru boleh (maks. 3 baris); spasi berlebih dirapikan, kosong = hapus
      bio = String(patch.bio).replace(/\r\n?/g, '\n').split('\n').map(l => l.replace(/[ \t]+/g, ' ').trim()).join('\n').replace(/\n{3,}/g, '\n\n').trim()
      // eslint-disable-next-line no-control-regex
      if (/[\u0000-\u0009\u000b-\u001f\u007f]/.test(bio)) throw new ValidationError('Bio mengandung karakter tidak valid')
      if ([...bio].length > 150) throw new ValidationError('Bio maksimal 150 karakter')
      if (bio.split('\n').length > 3) throw new ValidationError('Bio maksimal 3 baris')
      setBio = true
      bio = bio || null
    }
    let setUser = false
    let username: string | null = null
    if (patch.username != null) {
      username = String(patch.username).trim()
      if (!USERNAME_RE.test(username)) throw new ValidationError(USERNAME_MSG)
      setUser = true
    }
    if (!setName && !setUser && !setBio && !setHide && !setHideRead && !setHideFav && !setHideSeen) throw new ValidationError('Tidak ada perubahan')

    if (setUser) {
      const { rows } = await this.pool.query('SELECT ' + COLS + ' FROM users WHERE id = $1', [userId])
      const now = rows[0] as Row | undefined
      if (!now) throw new UnauthorizedError('Akun tidak ditemukan')
      if (now.username === username) setUser = false // sama persis: tidak dihitung sebagai penggantian
      else if (Number(now.usernameCooldownSec ?? 0) > 0) throw this.cooldownError(Number(now.usernameCooldownSec))
      if (!setName && !setUser && !setBio && !setHide && !setHideRead && !setHideFav && !setHideSeen) return toUser(now, this.cfg.ownerEmails)
    }

    try {
      const { rows } = await this.pool.query(
        `UPDATE users SET
           display_name = CASE WHEN $2::boolean THEN $3::text ELSE display_name END,
           username = CASE WHEN $4::boolean THEN $5::text ELSE username END,
           bio = CASE WHEN $6::boolean THEN $7::text ELSE bio END,
           username_changed_at = CASE WHEN $4::boolean THEN now() ELSE username_changed_at END,
           verified_hidden = CASE WHEN $8::boolean THEN $9::boolean ELSE verified_hidden END,
           reading_hidden = CASE WHEN $10::boolean THEN $11::boolean ELSE reading_hidden END,
           favorites_hidden = CASE WHEN $12::boolean THEN $13::boolean ELSE favorites_hidden END,
           last_seen_hidden = CASE WHEN $14::boolean THEN $15::boolean ELSE last_seen_hidden END
         WHERE id = $1 AND (NOT $4::boolean OR username_changed_at IS NULL OR username_changed_at <= now() - interval '${USERNAME_COOLDOWN_DAYS} days')
         RETURNING ` + COLS,
        [userId, setName, name, setUser, username, setBio, bio, setHide, hide, setHideRead, hideRead, setHideFav, hideFav, setHideSeen, hideSeen]
      )
      this.forgetRow(userId)
      if (rows[0]) return toUser(rows[0], this.cfg.ownerEmails)
    } catch (e) {
      if ((e as { code?: string }).code === '23505') throw new ConflictError('Username sudah dipakai')
      throw e
    }
    // 0 baris: akun hilang, atau balapan dengan penggantian lain -> baca ulang untuk pesan yang tepat
    const { rows } = await this.pool.query('SELECT ' + COLS + ' FROM users WHERE id = $1', [userId])
    if (!rows[0]) throw new UnauthorizedError('Akun tidak ditemukan')
    throw this.cooldownError(Number(rows[0].usernameCooldownSec ?? 0))
  }

  private cooldownError(sec: number) {
    return new AppError(429, 'USERNAME_COOLDOWN', `Username baru bisa diganti lagi dalam ${formatCooldown(sec)}`)
  }

  // ------------------------------------------------------------------ profil publik

  async publicProfile(userId: number): Promise<PublicProfile> {
    const { rows } = await this.pool.query(
      `SELECT u.id, u.username, u.email, u.display_name AS "displayName", u.bio, u.xp, u.verified, ${isPremiumSql('u')} AS premium, u.theme, u.frame, u.card, u.member_no AS "memberNo", u.owned_styles AS "ownedStyles", u.verified_hidden, u.reading_hidden, u.favorites_hidden, u.created_at AS "createdAt",
              CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END AS "avatarV",
              (SELECT count(*)::int FROM comments c WHERE c.user_id = u.id) AS "commentCount",
              COALESCE((SELECT array_agg(to_char(d.day, 'YYYY-MM-DD') ORDER BY d.day DESC) FROM (SELECT day FROM read_days WHERE user_id = u.id ORDER BY day DESC LIMIT 1000) d), '{}') AS "readDays"
         FROM users u WHERE u.id = $1`,
      [userId]
    )
    const r = rows[0]
    if (!r) throw new NotFoundError('Pengguna tidak ditemukan')
    const xp = Number(r.xp ?? 0)
    const email = String(r.email ?? '').toLowerCase()
    const isOwner = !!email && this.cfg.ownerEmails.includes(email)
    return {
      id: Number(r.id),
      username: r.username,
      displayName: r.displayName ?? '',
      bio: r.bio ?? '',
      avatarV: Number(r.avatarV ?? 0),
      xp,
      level: levelFor(xp).level,
      joinedAt: new Date(r.createdAt).getTime(),
      commentCount: Number(r.commentCount ?? 0),
      verified: (r.verified === true || isOwner) && r.verified_hidden !== true, // disembunyikan pemiliknya = tidak tampil publik
      isOwner,
      premium: r.premium === true,
      memberNo: Number(r.memberNo ?? 0),
      ...profileStyle({ ...r, premium: r.premium === true }),
      readingHidden: r.reading_hidden === true,
      favoritesHidden: r.favorites_hidden === true,
      streak: r.reading_hidden === true ? null : streakOf((r.readDays as string[] | undefined) ?? [])
    }
  }

  // ------------------------------------------------------------------ hapus akun

  /**
   * Hapus akun permanen. Semua yang terikat akun ikut terhapus lewat ON DELETE CASCADE (komentar, suara, XP, streak, pustaka, riwayat baca,
   * chat, pesanan premium, stiker, laporan, juara season, foto profil, dan baris akun itu sendiri); tag "membalas" di komentar orang lain dikosongkan.
   * Satu hal yang tidak ikut CASCADE: balasan Global Chat milik orang lain menyimpan SALINAN nama + isi pesan yang dibalas (tanpa FK),
   * jadi salinan itu dibersihkan dulu supaya nama & isi pesan akun yang dihapus tidak tertinggal.
   */
  async deleteAccount(userId: number): Promise<void> {
    await this.pool.query(
      `UPDATE chat_messages SET reply_user = 'Akun dihapus', reply_body = 'Pesan dihapus', reply_user_id = NULL
        WHERE reply_user_id = $1 OR reply_to IN (SELECT id FROM chat_messages WHERE user_id = $1)`,
      [userId]
    )
    const { rowCount } = await this.pool.query('DELETE FROM users WHERE id = $1', [userId])
    if (!rowCount) throw new UnauthorizedError('Akun tidak ditemukan')
  }

  // ------------------------------------------------------------------ foto profil

  async setAvatar(userId: number, img: Buffer, mime = 'image/jpeg'): Promise<AuthUser> {
    const same = await this.pool.query('SELECT (avatar = $2::bytea AND avatar_mime = $3) AS same FROM users WHERE id = $1', [userId, img, mime])
    if (same.rows[0]?.same === true) {
      const current = await this.pool.query('SELECT ' + COLS + ' FROM users WHERE id = $1', [userId])
      return toUser(current.rows[0], this.cfg.ownerEmails)
    }
    const { rows } = await this.pool.query('UPDATE users SET avatar = $2, avatar_mime = $3, avatar_v = avatar_v + 1 WHERE id = $1 RETURNING ' + COLS, [userId, img, mime])
    this.dropAvatar(userId)
    this.forgetRow(userId)
    if (!rows[0]) throw new UnauthorizedError('Akun tidak ditemukan')
    return toUser(rows[0], this.cfg.ownerEmails)
  }

  async clearAvatar(userId: number): Promise<AuthUser> {
    const { rows } = await this.pool.query(`UPDATE users SET avatar = NULL, avatar_mime = 'image/jpeg', avatar_v = avatar_v + 1 WHERE id = $1 RETURNING ` + COLS, [userId])
    this.dropAvatar(userId)
    this.forgetRow(userId)
    if (!rows[0]) throw new UnauthorizedError('Akun tidak ditemukan')
    return toUser(rows[0], this.cfg.ownerEmails)
  }

  async avatarOf(userId: number): Promise<{ data: Buffer; mime: string } | null> {
    const hit = this.avatarCache.get(userId)
    if (hit && Date.now() - hit.at < AVATAR_TTL_MS) {
      this.avatarCache.delete(userId)
      this.avatarCache.set(userId, hit)
      return hit
    }
    this.dropAvatar(userId)
    const { rows } = await this.pool.query('SELECT avatar, avatar_mime FROM users WHERE id = $1', [userId])
    const data = (rows[0]?.avatar as Buffer | null) ?? null
    if (!data) return null
    const entry = { data, mime: String(rows[0]?.avatar_mime ?? 'image/jpeg'), at: Date.now() }
    if (data.length <= AVATAR_CACHE_BYTES / 10) {
      this.avatarCache.set(userId, entry)
      this.avatarCacheBytes += data.length
      for (const k of this.avatarCache.keys()) {
        if (this.avatarCacheBytes <= AVATAR_CACHE_BYTES) break
        this.dropAvatar(k)
      }
    }
    return entry
  }

  // ------------------------------------------------------------------ google

  async google(idToken: string): Promise<AuthResult> {
    const clientId = this.cfg.googleClientId
    if (!clientId) throw new NotConfiguredError('Masuk dengan Google belum dikonfigurasi di server')
    const res = await this.http(`https://oauth2.googleapis.com/tokeninfo?id_token=${encodeURIComponent(String(idToken ?? ''))}`, { signal: AbortSignal.timeout(8000) }).catch(() => null)
    if (!res) throw new AppError(502, 'UPSTREAM_ERROR', 'Tidak bisa menghubungi Google')
    if (!res.ok) throw new UnauthorizedError('Token Google tidak valid')
    const t = (await res.json().catch(() => null)) as Record<string, string> | null
    if (!t) throw new UnauthorizedError('Token Google tidak valid')
    const issuerOk = t.iss === 'accounts.google.com' || t.iss === 'https://accounts.google.com'
    if (t.aud !== clientId || !issuerOk || Number(t.exp) * 1000 < Date.now() || String(t.email_verified) !== 'true' || !t.sub || !t.email) {
      throw new UnauthorizedError('Token Google tidak valid')
    }
    // 1) sudah pernah masuk dengan Google  2) email sama dengan akun yang ada (email Google terverifikasi) -> tautkan  3) buat baru
    let { rows } = await this.pool.query('SELECT ' + COLS + ' FROM users WHERE google_sub = $1', [t.sub])
    let firstLogin = false // pertama kali masuk dengan Google (akun baru / akun lama yang baru ditautkan)
    if (!rows[0]) {
      rows = (await this.pool.query('UPDATE users SET google_sub = $1 WHERE lower(email) = lower($2) AND google_sub IS NULL RETURNING ' + COLS, [t.sub, t.email])).rows
      firstLogin = !!rows[0]
    }
    if (!rows[0]) {
      rows = [await this.createSocial({ google_sub: t.sub, email: t.email }, slugUsername(t.email.split('@')[0]))]
      firstLogin = true
    }
    // Foto profil awal = foto akun Google (hanya sekali, tidak menimpa foto yang sudah ada; gagal = login tetap jalan).
    if (firstLogin) rows[0] = await this.importGoogleAvatar(rows[0], t.picture)
    // Email owner (sudah diverifikasi Google di atas) -> centang verified. 
    if (!rows[0].verified && this.cfg.ownerEmails.includes(t.email.toLowerCase())) {
      const upd = await this.pool.query('UPDATE users SET verified = true WHERE id = $1 RETURNING ' + COLS, [rows[0].id])
      if (upd.rows[0]) rows = upd.rows
    }
    return this.issue(rows[0])
  }

  /** Unduh foto akun Google (klaim `picture`) sebagai JPEG <= 300 KB; null bila tidak ada / bukan dari Google / terlalu besar / gagal. */
  private async fetchGooglePicture(picture: unknown): Promise<Buffer | null> {
    if (typeof picture !== 'string') return null
    let u: URL
    try {
      u = new URL(picture)
    } catch {
      return null
    }
    // Hanya host gambar Google: URL berasal dari token, tapi jangan pernah jadi jalan SSRF.
    if (u.protocol !== 'https:' || !/(^|\.)googleusercontent\.com$/.test(u.hostname)) return null
    const base = u.toString().replace(/=s\d+(-c)?$/, '')
    for (const size of [384, 192]) {
      const res = await this.http(`${base}=s${size}-c`, { signal: AbortSignal.timeout(4000) }).catch(() => null)
      if (!res?.ok) return null
      const img = Buffer.from(await res.arrayBuffer())
      if (isJpeg(img) && img.length <= MAX_AVATAR_BYTES) return img
    }
    return null
  }

  private async importGoogleAvatar(row: Row, picture: unknown): Promise<Row> {
    try {
      const img = await this.fetchGooglePicture(picture)
      if (!img) return row
      // `avatar IS NULL`: tidak pernah menimpa foto yang sudah dipilih pengguna.
      const { rows } = await this.pool.query(
        "UPDATE users SET avatar = $2, avatar_mime = 'image/jpeg', avatar_v = avatar_v + 1 WHERE id = $1 AND avatar IS NULL RETURNING " + COLS,
        [row.id, img]
      )
      return rows[0] ?? row
    } catch (e) {
      this.log.warn({ err: (e as Error).message }, 'foto Google gagal diimpor')
      return row
    }
  }

  /** Buat user dari login Google; username bentrok -> tambah angka acak. */
  private async createSocial(cols: { google_sub?: string; email?: string }, base: string): Promise<Row> {
    for (let i = 0; i < 6; i++) {
      const username = i === 0 ? base : `${base.slice(0, 16)}${Math.floor(Math.random() * 9000 + 1000)}`
      try {
        const { rows } = await this.pool.query(
          'INSERT INTO users (username, email, google_sub) VALUES ($1, $2, $3) RETURNING ' + COLS,
          [username, cols.email ?? null, cols.google_sub ?? null]
        )
        return rows[0]
      } catch (e) {
        const err = e as { code?: string; constraint?: string }
        if (err.code !== '23505') throw e
        if (err.constraint === 'users_username_lower') continue
        // email / google_sub bentrok = balapan dua request: ambil yang sudah ada
        const { rows } = await this.pool.query('SELECT ' + COLS + ' FROM users WHERE google_sub = $1 LIMIT 1', [cols.google_sub ?? null])
        if (rows[0]) return rows[0]
        throw new ConflictError('Email sudah terdaftar dengan akun lain')
      }
    }
    throw new ConflictError('Gagal membuat username, coba lagi')
  }
}
