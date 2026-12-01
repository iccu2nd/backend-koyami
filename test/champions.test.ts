import test from 'node:test'
import assert from 'node:assert/strict'
import { SeasonChampions } from '../src/services/champions.js'

const log = { warn() {}, info() {}, error() {} } as any
// 30 Jan 2027 03:00 WIB = awal season 2 -> season yang baru selesai: season 1 (1 Des – 29 Jan, 60 hari)
const NOW = Date.parse('2027-01-30T03:00:00+07:00')

function fakePool(pending: any[] = []) {
  const calls: { sql: string; p: any[] }[] = []
  return {
    calls,
    query: async (sql: string, p: any[] = []) => {
      calls.push({ sql, p })
      if (/INSERT INTO season_winners/.test(sql)) return { rowCount: 3, rows: [] }
      if (/FROM season_winners\s+WHERE notified_at IS NULL/.test(sql)) return { rows: pending }
      return { rows: [], rowCount: 0 }
    }
  }
}

test('finalize: membekukan season lalu sekali saja, lalu mengirim push ke tiap juara', async () => {
  const pending = [
    { season: 1, rank: 1, user_id: 7, season_xp: 900 },
    { season: 1, rank: 2, user_id: 3, season_xp: 500 }
  ]
  const pool = fakePool(pending)
  const sent: any[] = []
  const push = { configured: true, champion: async (...a: any[]) => (sent.push(a), true) }
  const svc = new SeasonChampions(pool as any, log, push)

  const r1 = await svc.finalize(NOW)
  assert.equal(r1.season, 1)
  assert.equal(r1.inserted, 3)
  assert.equal(r1.notified, 2)
  const ins = pool.calls.find(c => /INSERT INTO season_winners/.test(c.sql))!
  assert.deepEqual(ins.p, ['2026-12-01', '2027-01-30', 1]) // [awal season 1, awal season 2)
  assert.deepEqual(sent, [[7, 1, 900, 1], [3, 2, 500, 1]])
  assert.equal(pool.calls.filter(c => /UPDATE season_winners SET notified_at/.test(c.sql)).length, 2)

  const r2 = await svc.finalize(NOW + 60_000) // putaran berikutnya: season yang sama tidak dibekukan ulang
  assert.equal(r2.inserted, 0)
  assert.equal(pool.calls.filter(c => /INSERT INTO season_winners/.test(c.sql)).length, 1)
})

test('finalize: selama season 1 belum ada yang dibekukan', async () => {
  const pool = fakePool()
  const r = await new SeasonChampions(pool as any, log).finalize(Date.parse('2026-12-15T03:00:00+07:00'))
  assert.deepEqual([r.season, r.inserted], [0, 0])
  assert.equal(pool.calls.some(c => /INSERT INTO season_winners/.test(c.sql)), false)
})

test('finalize: push mati/gagal -> notified_at tidak ditandai (dicoba lagi nanti), tanpa push -> tidak menyentuh antrean', async () => {
  const pending = [{ season: 1, rank: 1, user_id: 7, season_xp: 900 }]
  const pool = fakePool(pending)
  const off = new SeasonChampions(pool as any, log, { configured: true, champion: async () => false })
  assert.equal((await off.finalize(NOW)).notified, 0)
  const boom = new SeasonChampions(pool as any, log, { configured: true, champion: async () => { throw new Error('fcm down') } })
  assert.equal((await boom.finalize(NOW)).notified, 0)
  assert.equal(pool.calls.filter(c => /UPDATE season_winners/.test(c.sql)).length, 0)

  const none = fakePool(pending)
  await new SeasonChampions(none as any, log).finalize(NOW)
  assert.equal(none.calls.some(c => /notified_at IS NULL/.test(c.sql)), false)
})

test('history: hitungan per peringkat + juara terbaru dengan weekStart = awal season 00.00 WIB', async () => {
  const pool = {
    query: async (sql: string) =>
      /GROUP BY rank/.test(sql)
        ? { rows: [{ rank: 1, n: 2 }, { rank: 3, n: 1 }] }
        : /FROM season_participants/.test(sql)
          ? { rows: [{ n: 5 }] }
          : { rows: [{ season: 2, ws: '2027-01-30', rank: 1, season_xp: 900 }, { season: 1, ws: '2026-12-01', rank: 3, season_xp: 400 }] }
  }
  const h = await new SeasonChampions(pool as any, log).history(7)
  assert.deepEqual([h.first, h.second, h.third], [2, 0, 1])
  assert.equal(h.played, 5)
  assert.equal(h.recent[0].weekStart, Date.parse('2027-01-29T17:00:00Z'))
  assert.deepEqual(h.recent.map(r => [r.season, r.rank]), [[2, 1], [1, 3]])
})

// ---- hadiah & pengumuman season ----
test('finalize: Veteran dicatat, frame juara dipasang otomatis hanya bila ada juara baru', async () => {
  const pool = fakePool()
  await new SeasonChampions(pool as any, log).finalize(NOW)
  const part = pool.calls.find(c => /INSERT INTO season_participants/.test(c.sql))!
  assert.deepEqual(part.p, ['2026-12-01', '2027-01-30', 1])
  assert.match(part.sql, /rank <= 3 OR r\.wxp >= 50/)
  const eq = pool.calls.find(c => /UPDATE users u SET frame/.test(c.sql))!
  assert.deepEqual(eq.p, [1])
  assert.match(eq.sql, /u\.frame IS NULL OR u\.frame = ''/) // tidak menimpa frame pilihan sendiri
})

function announcePool(claims: Record<string, boolean>, ending: any[] = []) {
  const calls: { sql: string; p: any[] }[] = []
  return {
    calls,
    query: async (sql: string, p: any[] = []) => {
      calls.push({ sql, p })
      if (/INSERT INTO season_notices/.test(sql)) return { rows: claims[p[1]] ? [{ season: p[0] }] : [] }
      if (/lag\(wxp\)/.test(sql)) return { rows: ending }
      return { rows: [], rowCount: 0 }
    }
  }
}

test('pengumuman: "season dimulai" dalam 2 hari pertama, sekali per season, hanya bila push siap', async () => {
  const starts: number[] = []
  const push = { configured: true, champion: async () => true, ready: async () => true, seasonStart: async (s: number) => (starts.push(s), true) }
  const pool = announcePool({ start: true })
  await new SeasonChampions(pool as any, log, push).finalize(Date.parse('2026-12-01T09:00:00+07:00'))
  assert.deepEqual(starts, [1])

  const lagi = announcePool({ start: false }) // sudah pernah diklaim (mis. setelah restart): tidak dikirim lagi
  await new SeasonChampions(lagi as any, log, push).finalize(Date.parse('2026-12-01T09:30:00+07:00'))
  assert.deepEqual(starts, [1])

  const telat = announcePool({ start: true }) // lewat 2 hari sejak awal season: tidak lagi diumumkan
  await new SeasonChampions(telat as any, log, push).finalize(Date.parse('2026-12-10T09:00:00+07:00'))
  assert.equal(telat.calls.some(c => /INSERT INTO season_notices/.test(c.sql)), false)

  const mati = announcePool({ start: true }) // push mati: jangan klaim, supaya bisa dikirim begitu menyala
  await new SeasonChampions(mati as any, log, { ...push, ready: async () => false }).finalize(Date.parse('2026-12-01T09:00:00+07:00'))
  assert.equal(mati.calls.some(c => /INSERT INTO season_notices/.test(c.sql)), false)
})

test('pengumuman: "segera berakhir" 3 hari terakhir, personal (peringkat + selisih XP), sekali per season', async () => {
  const got: any[] = []
  const push = { configured: true, champion: async () => true, ready: async () => true, seasonEnding: async (...a: any[]) => (got.push(a), true) }
  const rows = [{ user_id: 5, rank: 1, gap: 0 }, { user_id: 8, rank: 2, gap: 31 }]
  const pool = announcePool({ ending: true }, rows)
  // season 1 berakhir 30 Jan 00.00 WIB; 28 Jan 12.00 WIB = sisa 1,5 hari -> 2 hari
  await new SeasonChampions(pool as any, log, push).finalize(Date.parse('2027-01-28T12:00:00+07:00'))
  assert.deepEqual(got, [[5, 1, 1, 0, 2], [8, 1, 2, 31, 2]])
  const q = pool.calls.find(c => /lag\(wxp\)/.test(c.sql))!
  assert.deepEqual(q.p, ['2026-12-01', '2027-01-30'])

  const awal = announcePool({ ending: true }, rows) // jauh dari akhir season: tidak ada
  await new SeasonChampions(awal as any, log, push).finalize(Date.parse('2027-01-10T12:00:00+07:00'))
  assert.equal(awal.calls.some(c => /lag\(wxp\)/.test(c.sql)), false)
})
