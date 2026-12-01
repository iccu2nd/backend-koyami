import assert from 'node:assert/strict'
import test from 'node:test'
import { isPremiumSql, premiumXp } from '../src/core/premium.js'
import { PremiumService } from '../src/services/premium.js'

test('bonus XP premium dibulatkan ke atas', () => {
  assert.deepEqual([10, 5, 3, 1].map(premiumXp), [15, 8, 5, 2])
  assert.match(isPremiumSql('u'), /u\.premium OR .*u\.premium_until > now\(\)/)
})

test('tampilan profil: mengubah khusus Premium, mengosongkan boleh siapa saja, id tak dikenal ditolak', async () => {
  const calls: any[] = []
  const svc = new PremiumService({ async query(_s: string, p: any[]) { calls.push(p); return { rows: [] } } } as any)
  await assert.rejects(svc.setStyle(1, false, { frame: 'gold' }), /khusus Premium/)
  await svc.setStyle(1, false, { frame: '', theme: null })
  await svc.setStyle(1, true, { frame: 'neon' })
  assert.deepEqual(calls.at(-1), [1, false, null, true, 'neon'])
  await assert.rejects(svc.setStyle(1, true, { theme: 'hack' }), /Tema tidak valid/)
  await assert.rejects(svc.setStyle(1, true, {}), /Tidak ada perubahan/)
})

test('frame juara season: bukan Premium boleh memakai bila memang juara; peringkat kurang baik ditolak', async () => {
  const calls: any[] = []
  const svc = new PremiumService({
    async query(sql: string, p: any[]) {
      calls.push(p)
      return /min\(rank\)/.test(sql) ? { rows: [{ best: 2 }] } : { rows: [] }
    }
  } as any)
  await svc.setStyle(1, false, { frame: 'champ3' }) // juara terbaik #2 -> frame Top 3 boleh
  assert.deepEqual(calls.at(-1), [1, false, null, true, 'champ3'])
  await svc.setStyle(1, false, { frame: 'champ2' })
  await assert.rejects(svc.setStyle(1, false, { frame: 'champ1' }), /hadiah juara/)
  await assert.rejects(svc.setStyle(1, false, { frame: 'gold' }), /khusus Premium/) // frame biasa tetap Premium
  const none = new PremiumService({ async query() { return { rows: [{ best: null }] } } } as any)
  await assert.rejects(none.setStyle(1, true, { frame: 'champ3' }), /hadiah juara/) // Premium pun tak membuka frame juara
})
