import assert from 'node:assert/strict'
import test from 'node:test'
import { COIN_RULES, STREAK_BONUS, earnAmount, streakBonusFor, streakRef, wibDayStr } from '../src/core/coins.js'
import { CoinService } from '../src/services/coins.js'
import { ShopService, checkPayload, ownedKey } from '../src/services/shop.js'

const DAY = 86_400_000

interface U { coins: number; premium: boolean; premiumUntil: number; owned: string[] }

/** Basis data palsu yang meniru pernyataan SQL yang dipakai Coins & Shop (termasuk BEGIN/ROLLBACK dan indeks unik ledger). */
function fakeDb(users: Record<number, Partial<U>>) {
  const state = {
    users: new Map<number, U>(Object.entries(users).map(([id, u]) => [Number(id), { coins: 0, premium: false, premiumUntil: 0, owned: [], ...u }])),
    ledger: [] as { user: number; delta: number; balance: number; kind: string; ref: string | null; note: string | null }[],
    purchases: [] as { user: number; item: string; price: number }[]
  }
  const items = new Map<string, any>([
    ['premium_7d', { id: 'premium_7d', kind: 'premium', name: 'Premium 7 Hari', description: '', price: 150, payload: { days: 7 } }],
    ['frame_gold', { id: 'frame_gold', kind: 'frame', name: 'Frame Gold', description: '', price: 300, payload: { id: 'gold' } }],
    ['rusak', { id: 'rusak', kind: 'frame', name: 'Rusak', description: '', price: 10, payload: { id: 'bukan-frame' } }]
  ])
  let snap: string | null = null
  const dump = () => JSON.stringify({ u: [...state.users], l: state.ledger, p: state.purchases })
  const load = (s: string) => {
    const o = JSON.parse(s)
    state.users = new Map(o.u)
    state.ledger = o.l
    state.purchases = o.p
  }
  const premiumNow = (u: U) => u.premium || u.premiumUntil > Date.now()
  const client = {
    released: 0,
    async query(sql: string, p: any[] = []): Promise<{ rows: any[]; rowCount?: number }> {
      if (sql === 'BEGIN') return (snap = dump()), { rows: [] }
      if (sql === 'COMMIT') return (snap = null), { rows: [] }
      if (sql === 'ROLLBACK') return (snap && load(snap), (snap = null), { rows: [] })
      const u = state.users.get(Number(p[0]))
      if (/SELECT coins, premium, owned_styles FROM users/.test(sql)) return { rows: u ? [{ coins: u.coins, premium: u.premium, owned_styles: u.owned }] : [] }
      if (/SELECT coins FROM users WHERE id = \$1 FOR UPDATE/.test(sql)) return { rows: u ? [{ coins: u.coins }] : [] }
      if (/AS premium FROM users/.test(sql)) return { rows: u ? [{ premium: premiumNow(u) }] : [] }
      if (/FROM shop_items WHERE id = \$1 AND active/.test(sql)) return { rows: items.has(p[0]) ? [items.get(p[0])] : [] }
      if (/SELECT balance FROM coin_transactions/.test(sql)) {
        const hit = state.ledger.find(l => l.user === p[0] && l.kind === 'purchase' && l.ref === p[1])
        return { rows: hit ? [{ balance: hit.balance }] : [] }
      }
      if (/INSERT INTO coin_transactions/.test(sql)) {
        const [user, delta, balance, kind, ref, note] = p
        if (ref !== null && state.ledger.some(l => l.user === user && l.kind === kind && l.ref === ref)) return { rows: [] } // indeks unik
        state.ledger.push({ user, delta, balance, kind, ref, note })
        return { rows: [{ id: state.ledger.length }] }
      }
      if (/UPDATE users SET coins = \$2/.test(sql)) return (u!.coins = p[1]), { rows: [] }
      if (/UPDATE users SET premium_until/.test(sql)) return (u!.premiumUntil = Math.max(u!.premiumUntil, Date.now()) + p[1] * DAY), { rows: [] }
      if (/UPDATE users SET owned_styles = array_append/.test(sql)) return u!.owned.push(p[1]), { rows: [] }
      if (/INSERT INTO shop_purchases/.test(sql)) return state.purchases.push({ user: p[0], item: p[1], price: p[4] }), { rows: [] }
      if (/SELECT rank, user_id FROM season_winners/.test(sql)) return { rows: [{ rank: 1, user_id: 1 }, { rank: 3, user_id: 2 }, { rank: 4, user_id: 1 }] }
      throw new Error('SQL tak dikenal di fake: ' + sql.slice(0, 80))
    },
    release() {
      client.released++
    }
  }
  const pool = { connect: async () => client, query: (s: string, p?: any[]) => client.query(s, p) } as any
  return { pool, state, client }
}

test('aturan: pengali Premium, tonggak streak, ref unik per rangkaian', () => {
  assert.equal(earnAmount(COIN_RULES.daily, false), 10)
  assert.equal(earnAmount(COIN_RULES.daily, true), 15)
  assert.deepEqual([6, 7, 8, 30].map(streakBonusFor), [0, STREAK_BONUS[7], 0, STREAK_BONUS[30]])
  const now = Date.parse('2026-12-10T12:00:00+07:00')
  assert.equal(wibDayStr(now), '2026-12-10')
  assert.equal(streakRef(7, now), 'm7:2026-12-04') // streak 7 hari yang berakhir 10 Des dimulai 4 Des
  assert.equal(streakRef(7, now + DAY), 'm7:2026-12-05') // rangkaian lain -> ref lain
})

test('Coins harian: sekali per ref, Premium dapat 1,5x, tercatat di buku besar', async () => {
  const db = fakeDb({ 1: {}, 2: { premium: true } })
  const svc = new CoinService(db.pool)
  assert.equal(await svc.earn(1, 'daily', '2026-12-10'), 10)
  assert.equal(await svc.earn(1, 'daily', '2026-12-10'), 0) // ref sama -> tidak dobel
  assert.equal(await svc.earn(1, 'readday', '2026-12-10'), 10) // jenis lain, ref sama -> boleh
  assert.equal(await svc.earn(2, 'daily', '2026-12-10'), 15)
  assert.equal(db.state.users.get(1)!.coins, 20)
  assert.equal(db.state.users.get(2)!.coins, 15)
  assert.deepEqual(db.state.ledger.map(l => [l.user, l.delta, l.balance, l.kind]), [[1, 10, 10, 'daily'], [1, 10, 20, 'readday'], [2, 15, 15, 'daily']])
  assert.equal(db.client.released, 4) // tiap earn() memakai satu koneksi dan mengembalikannya
})

test('bonus streak: hanya tonggak, hanya bila sudah baca hari ini, sekali per rangkaian', async () => {
  const db = fakeDb({ 1: {} })
  const svc = new CoinService(db.pool)
  const now = Date.parse('2026-12-10T12:00:00+07:00')
  assert.equal(await svc.streakBonus(1, 6, true, now), 0)
  assert.equal(await svc.streakBonus(1, 7, false, now), 0) // belum baca hari ini
  assert.equal(await svc.streakBonus(1, 7, true, now), 50)
  assert.equal(await svc.streakBonus(1, 7, true, now), 0) // laporan baca berikutnya di hari yang sama
  assert.equal(db.state.users.get(1)!.coins, 50)
})

test('hadiah juara season: hanya Top 3, sekali per season', async () => {
  const db = fakeDb({ 1: {}, 2: {} })
  const svc = new CoinService(db.pool)
  assert.equal(await svc.rewardSeason(3), 2) // peringkat 4 tidak dapat
  assert.equal(await svc.rewardSeason(3), 0) // dijalankan ulang -> tidak dobel
  assert.equal(db.state.users.get(1)!.coins, 500)
  assert.equal(db.state.users.get(2)!.coins, 150)
})

test('beli Premium: saldo dipotong, masa Premium menumpuk, riwayat tercatat', async () => {
  const db = fakeDb({ 1: { coins: 400 } })
  const shop = new ShopService(db.pool)
  const r = await shop.buy(1, 'premium_7d')
  assert.equal(r.balance, 250)
  assert.equal(r.duplicate, false)
  const first = db.state.users.get(1)!.premiumUntil
  assert.ok(first > Date.now() + 6.9 * DAY)
  await shop.buy(1, 'premium_7d')
  assert.ok(db.state.users.get(1)!.premiumUntil > first + 6.9 * DAY) // menumpuk, bukan menimpa
  assert.equal(db.state.users.get(1)!.coins, 100)
  assert.equal(db.state.purchases.length, 2)
  assert.deepEqual(db.state.ledger.map(l => l.delta), [-150, -150])
})

test('saldo kurang: 402 dan tidak ada yang berubah', async () => {
  const db = fakeDb({ 1: { coins: 299 } })
  const shop = new ShopService(db.pool)
  await assert.rejects(shop.buy(1, 'frame_gold'), (e: any) => e.status === 402 && e.code === 'INSUFFICIENT_COINS')
  const u = db.state.users.get(1)!
  assert.deepEqual([u.coins, u.owned.length, db.state.ledger.length, db.state.purchases.length], [299, 0, 0, 0])
})

test('frame: dimiliki permanen, beli lagi = 409; Premium permanen tidak bisa beli Premium', async () => {
  const db = fakeDb({ 1: { coins: 1000 }, 2: { coins: 1000, premium: true } })
  const shop = new ShopService(db.pool)
  await shop.buy(1, 'frame_gold')
  assert.deepEqual(db.state.users.get(1)!.owned, ['frame:gold'])
  await assert.rejects(shop.buy(1, 'frame_gold'), (e: any) => e.status === 409)
  assert.equal(db.state.users.get(1)!.coins, 700) // tidak ditagih lagi
  await assert.rejects(shop.buy(2, 'premium_7d'), (e: any) => e.status === 409)
  assert.equal(db.state.users.get(2)!.coins, 1000)
})

test('requestId: tap ganda / retry tidak menagih dua kali', async () => {
  const db = fakeDb({ 1: { coins: 1000 } })
  const shop = new ShopService(db.pool)
  const a = await shop.buy(1, 'premium_7d', 'req-abcdef01')
  const b = await shop.buy(1, 'premium_7d', 'req-abcdef01')
  assert.equal(a.duplicate, false)
  assert.equal(b.duplicate, true)
  assert.equal(db.state.users.get(1)!.coins, 850)
  assert.equal(db.state.purchases.length, 1)
  await assert.rejects(shop.buy(1, 'premium_7d', 'x'), /requestId tidak valid/)
})

test('input & katalog rusak ditolak sebelum menagih', async () => {
  const db = fakeDb({ 1: { coins: 1000 } })
  const shop = new ShopService(db.pool)
  await assert.rejects(shop.buy(1, 'NOPE!'), /itemId tidak valid/)
  await assert.rejects(shop.buy(1, 'tidak_ada'), (e: any) => e.status === 404)
  await assert.rejects(shop.buy(1, 'rusak'), (e: any) => e.code === 'ITEM_INVALID')
  assert.equal(db.state.users.get(1)!.coins, 1000)
})

test('validasi payload item & kunci kepemilikan', () => {
  assert.deepEqual(checkPayload('premium', { days: 30 }), { days: 30 })
  assert.throws(() => checkPayload('premium', { days: 0 }), /payload.days/)
  assert.throws(() => checkPayload('frame', { id: 'champ1' }), /payload.id/) // frame juara tidak dijual
  for (const id of ['sakura', 'momiji', 'kitsune', 'oni', 'crown']) assert.deepEqual(checkPayload('frame', { id }), { id }) // frame bergambar
  assert.throws(() => checkPayload('theme', {}), /payload.id/)
  assert.throws(() => checkPayload('xp', {}), /kind harus/)
  assert.equal(ownedKey('frame', { id: 'gold' }), 'frame:gold')
  assert.equal(ownedKey('premium', { days: 7 }), null)
})

test('admin: atur saldo / tambah-kurangi, tidak boleh minus', async () => {
  const db = fakeDb({ 1: { coins: 100 } })
  const svc = new CoinService(db.pool)
  assert.equal(await svc.adminAdjust(1, { delta: 50 }, 'kompensasi'), 150)
  assert.equal(await svc.adminAdjust(1, { balance: 20 }), 20)
  assert.equal(await svc.adminAdjust(1, { balance: 20 }), 20) // tidak berubah = tidak ada catatan baru
  await assert.rejects(svc.adminAdjust(1, { delta: -21 }), /minus/)
  await assert.rejects(svc.adminAdjust(1, {}), /salah satu/)
  assert.deepEqual(db.state.ledger.map(l => [l.delta, l.balance, l.kind]), [[50, 150, 'admin'], [-130, 20, 'admin']])
})
