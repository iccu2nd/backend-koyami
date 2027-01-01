import { syncDevAccounts } from './dev.js'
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
  displayName: string
  bio: string
  usernameCooldownSec: number
  xp: number
  level: number
  levelXp: number
  levelNeed: number
  avatarV: number
  verified: boolean
  isOwner: boolean
  premium: boolean
  premiumUntil: number
  theme: string
  frame: string
  card: string
  memberNo: number
  coins: number
  ownedStyles: string[]
  verifiedHidden: boolean
  hidePill: boolean
  profileVisibility: string
  readingHidden: boolean
  favoritesHidden: boolean
  commentsHidden: boolean
  lastSeenHidden: boolean
  gender: string
  mutedUntil: number
  muteReason: string
}
interface PublicProfile {
  hidePill: boolean
  /** internal: boleh tidaknya status online ditampilkan; dibuang di route */
  showOnline?: boolean
  id: number
  username: string
  displayName: string
  bio: string
  avatarV: number
  xp: number
  level: number
  joinedAt: number
  commentCount: number
  verified: boolean
  isOwner: boolean
  premium: boolean
  theme: string
  frame: string
  card: string
  memberNo: number
  likes: number
  /** apakah pelihat sudah menyukai profil ini */
  liked: boolean
  /** true = profil privat dan pelihat bukan teman: isinya dikosongkan. */
  locked: boolean
  visibility: string
  readingHidden: boolean
  favoritesHidden: boolean
  commentsHidden: boolean
  gender: string
  streak: Streak | null
}
interface AuthResult {
  token: string
  user: AuthUser
}
type Log = { warn: (o: object, m?: string) => void; error: (o: object, m?: string) => void }

const USERNAME_COOLDOWN_DAYS = 7
const COLS = `id, profile_visibility AS "profileVisibility", username, email, display_name AS "displayName", bio, gender, xp, coins, owned_styles AS "ownedStyles", verified, ${isPremiumSql()} AS premium, CASE WHEN premium_until IS NOT NULL AND premium_until > now() THEN (EXTRACT(EPOCH FROM premium_until) * 1000)::bigint ELSE 0 END AS "premiumUntil", theme, frame, card, member_no AS "memberNo", verified_hidden AS "verifiedHidden", hide_pill AS "hidePill", reading_hidden AS "readingHidden", favorites_hidden AS "favoritesHidden", comments_hidden AS "commentsHidden", last_seen_hidden AS "lastSeenHidden", CASE WHEN avatar IS NULL THEN 0 ELSE avatar_v END AS "avatarV", COALESCE(GREATEST(0, CEIL(EXTRACT(EPOCH FROM (username_changed_at + interval '${USERNAME_COOLDOWN_DAYS} days' - now()))))::int, 0) AS "usernameCooldownSec", banned_at AS "bannedAt", ban_reason AS "banReason", muted_until AS "mutedUntil", mute_reason AS "muteReason", token_version AS "tokenVersion"`

type Row = { id: number; username: string; displayName?: string | null; bio?: string | null; gender?: string | null; xp?: number; coins?: number | string | null; ownedStyles?: string[] | null; verified?: boolean; premium?: boolean; premiumUntil?: number | string | null; theme?: string | null; frame?: string | null; card?: string | null; memberNo?: number | null; hidePill?: boolean; verifiedHidden?: boolean; readingHidden?: boolean; favoritesHidden?: boolean; commentsHidden?: boolean; profileVisibility?: string; lastSeenHidden?: boolean; avatarV?: number; usernameCooldownSec?: number | string | null; email?: string | null; bannedAt?: Date | string | null; banReason?: string | null; mutedUntil?: Date | string | null; muteReason?: string | null; tokenVersion?: number | null }
const mutedUntilMs = (v: Date | string | null | undefined, now = Date.now()): number => {
  const t = v ? new Date(v).getTime() : 0
  return t > now ? t : 0
}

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
  hidePill: r.hidePill === true,
  profileVisibility: r.profileVisibility ?? 'public',
  readingHidden: r.readingHidden === true,
  favoritesHidden: r.favoritesHidden === true,
  commentsHidden: r.commentsHidden === true,
  lastSeenHidden: r.lastSeenHidden === true,
  gender: genderOf(r.gender),
  mutedUntil: mutedUntilMs(r.mutedUntil),
  muteReason: r.muteReason ?? '',
  usernameCooldownSec: Number(r.usernameCooldownSec ?? 0),
  xp,
  level: lv.level,
  levelXp: lv.into,
  levelNeed: lv.need
  }
}

const likedToday = (alias: string) => `(${alias}.created_at AT TIME ZONE 'Asia/Jakarta')::date = (now() AT TIME ZONE 'Asia/Jakarta')::date`

const genderOf = (v: unknown): string => (v === 'male' || v === 'female' ? v : '')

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
    else if (cfg.jwtSecret.length < 32) this.log.warn({}, 'JWT_SECRET terlalu pendek (< 32 karakter): ganti dengan teks acak panjang!')
    this.secret = cfg.jwtSecret || randomBytes(32).toString('hex')
  }

  get googleClientId() {
    return this.cfg.googleClientId || null
  }

  private assertNotBanned(r: Row) {
    if (r.bannedAt && !this.cfg.ownerEmails.includes((r.email ?? '').toLowerCase())) {
      throw new AppError(403, 'BANNED', `Akun diblokir${r.banReason ? `: ${r.banReason}` : ''}`)
    }
  }

  private issue(u: Row): AuthResult {
    this.assertNotBanned(u)
    return { token: signToken(u.id, this.secret, this.cfg.tokenTtlSec, Date.now(), u.tokenVersion ?? 0), user: toUser(u, this.cfg.ownerEmails) }
  }

  viewerId(authorization: string | undefined): number | null {
    const m = /^Bearer (.+)$/.exec(authorization ?? '')
    return (m ? verifyToken(m[1], this.secret) : null)?.sub ?? null
  }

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

  async requireOwner(authorization: string | undefined): Promise<AuthUser> {
    const u = await this.me(authorization)
    if (!u.isOwner) throw new AppError(403, 'FORBIDDEN', 'Hanya owner yang boleh mengakses panel admin')
    return u
  }

  async updateProfile(userId: number, patch: { displayName?: string | null; username?: string | null; bio?: string | null; verifiedHidden?: boolean; readingHidden?: boolean; favoritesHidden?: boolean; commentsHidden?: boolean; lastSeenHidden?: boolean; profileVisibility?: string; gender?: string | null }): Promise<AuthUser> {
    const vis = patch.profileVisibility
    const setPriv = typeof vis === 'string'
    if (setPriv && !['public', 'friends'].includes(vis!)) throw new ValidationError('Pilihan privasi tidak valid')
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
      if (/[\u0000-\u001f\u007f]/.test(name)) throw new ValidationError('Nama mengandung karakter tidak valid')
      if ([...name].length > 30) throw new ValidationError('Nama maksimal 30 karakter')
      setName = true
      name = name || null
    }
    let setBio = false
    let bio: string | null = null
    if (patch.bio != null) {
      bio = String(patch.bio).replace(/\r\n?/g, '\n').split('\n').map(l => l.replace(/[ \t]+/g, ' ').trim()).join('\n').replace(/\n{3,}/g, '\n\n').trim()
      if (/[\u0000-\u0009\u000b-\u001f\u007f]/.test(bio)) throw new ValidationError('Bio mengandung karakter tidak valid')
      if ([...bio].length > 150) throw new ValidationError('Bio maksimal 150 karakter')
      if (bio.split('\n').length > 3) throw new ValidationError('Bio maksimal 3 baris')
      setBio = true
      bio = bio || null
    }
    let setGender = false
    let gender: string | null = null
    if (patch.gender != null) {
      const g = String(patch.gender).trim().toLowerCase()
      if (g !== '' && g !== 'male' && g !== 'female') throw new ValidationError('Gender tidak valid')
      setGender = true
      gender = g || null
    }
    let setUser = false
    let username: string | null = null
    if (patch.username != null) {
      username = String(patch.username).trim()
      if (!USERNAME_RE.test(username)) throw new ValidationError(USERNAME_MSG)
      setUser = true
    }
    if (!setName && !setUser && !setBio && !setHide && !setHideRead && !setHideFav && !setHideSeen && !setGender && !setPriv && typeof patch.commentsHidden !== 'boolean') throw new ValidationError('Tidak ada perubahan')

    if (setUser) {
      const { rows } = await this.pool.query('SELECT ' + COLS + ' FROM users WHERE id = $1', [userId])
      const now = rows[0] as Row | undefined
      if (!now) throw new UnauthorizedError('Akun tidak ditemukan')
      if (now.username === username) setUser = false
      else if (Number(now.usernameCooldownSec ?? 0) > 0) throw this.cooldownError(Number(now.usernameCooldownSec))
      if (!setName && !setUser && !setBio && !setHide && !setHideRead && !setHideFav && !setHideSeen && !setGender && !setPriv && typeof patch.commentsHidden !== 'boolean') return toUser(now, this.cfg.ownerEmails)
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
           last_seen_hidden = CASE WHEN $14::boolean THEN $15::boolean ELSE last_seen_hidden END,
           gender = CASE WHEN $16::boolean THEN $17::text ELSE gender END,
           profile_visibility = CASE WHEN $18::boolean THEN $19::text ELSE profile_visibility END,
           comments_hidden = COALESCE($20::boolean, comments_hidden)
         WHERE id = $1 AND (NOT $4::boolean OR username_changed_at IS NULL OR username_changed_at <= now() - interval '${USERNAME_COOLDOWN_DAYS} days')
         RETURNING ` + COLS,
        [userId, setName, name, setUser, username, setBio, bio, setHide, hide, setHideRead, hideRead, setHideFav, hideFav, setHideSeen, hideSeen, setGender, gender, setPriv, vis ?? null, typeof patch.commentsHidden === 'boolean' ? patch.commentsHidden : null]
      )
      this.forgetRow(userId)
      if (rows[0]) return toUser(rows[0], this.cfg.ownerEmails)
    } catch (e) {
      if ((e as { code?: string }).code === '23505') throw new ConflictError('Username sudah dipakai')
      throw e
    }
    const { rows } = await this.pool.query('SELECT ' + COLS + ' FROM users WHERE id = $1', [userId])
    if (!rows[0]) throw new UnauthorizedError('Akun tidak ditemukan')
    throw this.cooldownError(Number(rows[0].usernameCooldownSec ?? 0))
  }

  private cooldownError(sec: number) {
    return new AppError(429, 'USERNAME_COOLDOWN', `Username baru bisa diganti lagi dalam ${formatCooldown(sec)}`)
  }

  async canView(userId: number, viewerId?: number): Promise<boolean> {
    if (viewerId === userId) return true
    // yang diblokir pemilik tidak bisa melihat isi profil, sekalipun profilnya publik
    if (viewerId && (await this.pool.query('SELECT 1 FROM user_blocks WHERE blocker_id = $1 AND blocked_id = $2', [userId, viewerId])).rows.length) return false
    const { rows } = await this.pool.query('SELECT profile_visibility FROM users WHERE id = $1', [userId])
    const vis = rows[0]?.profile_visibility ?? 'public'
    if (vis === 'public') return true
    if (!viewerId) return false
    const f = await this.pool.query('SELECT 1 FROM friendships WHERE accepted AND user_a = $1 AND user_b = $2', [Math.min(userId, viewerId), Math.max(userId, viewerId)])
    return f.rows.length > 0
  }

  /** Komentar di profil: pemilik selalu boleh; orang lain hanya bila profil terlihat dan tidak disembunyikan. */
  async canViewComments(userId: number, viewerId?: number): Promise<boolean> {
    if (viewerId === userId) return true
    if (!(await this.canView(userId, viewerId))) return false
    const { rows } = await this.pool.query('SELECT comments_hidden FROM users WHERE id = $1', [userId])
    return rows[0]?.comments_hidden !== true
  }

  async publicProfile(userId: number, viewerId?: number): Promise<PublicProfile> {
    const { rows } = await this.pool.query(
      `SELECT u.id, u.username, u.email, u.display_name AS "displayName", u.bio, u.gender, u.xp, u.verified, ${isPremiumSql('u')} AS premium, u.theme, u.frame, u.card, u.member_no AS "memberNo", u.owned_styles AS "ownedStyles", u.verified_hidden, u.hide_pill, u.last_seen_hidden, u.reading_hidden, u.favorites_hidden, u.comments_hidden, u.profile_visibility, u.created_at AS "createdAt",
              CASE WHEN u.avatar IS NULL THEN 0 ELSE u.avatar_v END AS "avatarV",
              (SELECT count(*)::int FROM comments c WHERE c.user_id = u.id) AS "commentCount",
              u.likes_count AS "likes",
              EXISTS (SELECT 1 FROM profile_likes l WHERE l.user_id = u.id AND l.liker_id = $2::int AND ${likedToday('l')}) AS "liked",
              COALESCE((SELECT array_agg(to_char(d.day, 'YYYY-MM-DD') ORDER BY d.day DESC) FROM (SELECT day FROM read_days WHERE user_id = u.id ORDER BY day DESC LIMIT 1000) d), '{}') AS "readDays"
         FROM users u WHERE u.id = $1`,
      [userId, viewerId ?? null]
    )
    const r = rows[0]
    if (!r) throw new NotFoundError('Pengguna tidak ditemukan')
    const xp = Number(r.xp ?? 0)
    const email = String(r.email ?? '').toLowerCase()
    const isOwner = !!email && this.cfg.ownerEmails.includes(email)
    const locked = !(await this.canView(userId, viewerId))
    const profile: PublicProfile = {
      locked,
      showOnline: !locked && r.last_seen_hidden !== true,
      visibility: r.profile_visibility ?? 'public',
      id: Number(r.id),
      username: r.username,
      displayName: r.displayName ?? '',
      bio: r.bio ?? '',
      avatarV: Number(r.avatarV ?? 0),
      xp,
      level: levelFor(xp).level,
      joinedAt: new Date(r.createdAt).getTime(),
      commentCount: Number(r.commentCount ?? 0),
      likes: Number(r.likes ?? 0),
      liked: r.liked === true,
      verified: (r.verified === true || isOwner) && r.verified_hidden !== true,
      isOwner,
      premium: r.premium === true,
      hidePill: r.hide_pill === true,
      memberNo: Number(r.memberNo ?? 0),
      ...profileStyle({ ...r, premium: r.premium === true }),
      readingHidden: r.reading_hidden === true,
      favoritesHidden: r.favorites_hidden === true,
      commentsHidden: r.comments_hidden === true,
      gender: genderOf(r.gender),
      streak: r.reading_hidden === true ? null : streakOf((r.readDays as string[] | undefined) ?? [])
    }
    return locked ? { ...profile, bio: '', xp: 0, commentCount: 0, streak: null } : profile
  }

  /** Suka / batal suka profil; aman dipanggil berulang. */
  async setProfileLike(userId: number, likerId: number, on: boolean): Promise<void> {
    if (userId === likerId) throw new ValidationError('Tidak bisa menyukai profil sendiri')
    if (!on) {
      await this.pool.query(
        `WITH del AS (DELETE FROM profile_likes l WHERE l.user_id = $1 AND l.liker_id = $2 AND ${likedToday('l')} RETURNING 1)
         UPDATE users SET likes_count = GREATEST(0, likes_count - 1) WHERE id = $1 AND EXISTS (SELECT 1 FROM del)`,
        [userId, likerId]
      )
      return
    }
    const { rows } = await this.pool.query('SELECT 1 FROM users WHERE id = $1', [userId])
    if (!rows.length) throw new NotFoundError('Pengguna tidak ditemukan')
    if (!(await this.canView(userId, likerId))) throw new ValidationError('Profil ini tidak bisa disukai')
    await this.pool.query(
      `WITH ins AS (
         INSERT INTO profile_likes AS l (user_id, liker_id) VALUES ($1, $2)
         ON CONFLICT (user_id, liker_id) DO UPDATE SET created_at = now() WHERE NOT (${likedToday('l')})
         RETURNING 1
       )
       UPDATE users SET likes_count = likes_count + 1 WHERE id = $1 AND EXISTS (SELECT 1 FROM ins)`,
      [userId, likerId]
    )
  }

  async deleteAccount(userId: number): Promise<void> {
    await this.pool.query(
      `UPDATE chat_messages SET reply_user = 'Akun dihapus', reply_body = 'Pesan dihapus', reply_user_id = NULL
        WHERE reply_user_id = $1 OR reply_to IN (SELECT id FROM chat_messages WHERE user_id = $1)`,
      [userId]
    )
    const { rowCount } = await this.pool.query('DELETE FROM users WHERE id = $1', [userId])
    if (!rowCount) throw new UnauthorizedError('Akun tidak ditemukan')
  }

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
    let { rows } = await this.pool.query('SELECT ' + COLS + ' FROM users WHERE google_sub = $1', [t.sub])
    let firstLogin = false
    if (!rows[0]) {
      rows = (await this.pool.query('UPDATE users SET google_sub = $1 WHERE lower(email) = lower($2) AND google_sub IS NULL RETURNING ' + COLS, [t.sub, t.email])).rows
      firstLogin = !!rows[0]
    }
    if (!rows[0]) {
      rows = [await this.createSocial({ google_sub: t.sub, email: t.email }, slugUsername(t.email.split('@')[0]))]
      firstLogin = true
    }
    if (firstLogin) rows[0] = await this.importGoogleAvatar(rows[0], t.picture)
    if (!rows[0].verified && this.cfg.ownerEmails.includes(t.email.toLowerCase())) {
      const upd = await this.pool.query('UPDATE users SET verified = true WHERE id = $1 RETURNING ' + COLS, [rows[0].id])
      if (upd.rows[0]) rows = upd.rows
    }
    if (this.cfg.devEmails?.includes(t.email.toLowerCase())) {
      await syncDevAccounts(this.pool, this.cfg.devEmails)
      this.forgetRow(rows[0].id)
      rows = (await this.pool.query('SELECT ' + COLS + ' FROM users WHERE id = $1', [rows[0].id])).rows
    }
    return this.issue(rows[0])
  }

  private async fetchGooglePicture(picture: unknown): Promise<Buffer | null> {
    if (typeof picture !== 'string') return null
    let u: URL
    try {
      u = new URL(picture)
    } catch {
      return null
    }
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
        const { rows } = await this.pool.query('SELECT ' + COLS + ' FROM users WHERE google_sub = $1 LIMIT 1', [cols.google_sub ?? null])
        if (rows[0]) return rows[0]
        throw new ConflictError('Email sudah terdaftar dengan akun lain')
      }
    }
    throw new ConflictError('Gagal membuat username, coba lagi')
  }
}
