// Jalankan SEKALI bila server pernah memakai R2: menyalin foto profil dari R2 kembali ke database.
// DATABASE_URL=... R2_PUBLIC_URL=https://... node scripts/pulihkan-avatar.mjs
import pg from 'pg'

const base = process.env.R2_PUBLIC_URL?.replace(/\/+$/, '')
if (!process.env.DATABASE_URL || !base) throw new Error('Isi DATABASE_URL dan R2_PUBLIC_URL')

const db = new pg.Client({ connectionString: process.env.DATABASE_URL })
await db.connect()
const { rows } = await db.query('SELECT id FROM users WHERE octet_length(avatar) = 0')
let ok = 0
for (const { id } of rows) {
  try {
    const res = await fetch(`${base}/avatars/${id}?t=${Date.now()}`, { signal: AbortSignal.timeout(15_000) })
    if (!res.ok) throw new Error(`HTTP ${res.status}`)
    const img = Buffer.from(await res.arrayBuffer())
    if (!img.length) throw new Error('file kosong')
    await db.query('UPDATE users SET avatar = $2, avatar_v = avatar_v + 1 WHERE id = $1 AND octet_length(avatar) = 0', [id, img])
    ok++
  } catch (e) {
    console.warn('gagal', id, e.message)
  }
}
console.log(`${ok}/${rows.length} foto dipulihkan`)
await db.end()
