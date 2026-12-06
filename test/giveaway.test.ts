import assert from 'node:assert/strict'
import { test } from 'node:test'
import { GIVEAWAY_MAX_TOTAL, GIVEAWAY_MAX_WINNERS, giveawayInfo, splitGiveaway } from '../src/core/giveaway.js'

const sum = (a: number[]) => a.reduce((x, y) => x + y, 0)

test('giveaway equal: rata, sisa ke pengambil awal', () => {
  assert.deepEqual(splitGiveaway(100, 4, 'equal'), [25, 25, 25, 25])
  assert.deepEqual(splitGiveaway(10, 3, 'equal'), [4, 3, 3])
  assert.deepEqual(splitGiveaway(5, 1, 'equal'), [5])
})

test('giveaway rank: menurun, minimal 1, jumlah tepat total', () => {
  assert.deepEqual(splitGiveaway(100, 2, 'rank'), [67, 33])
  assert.deepEqual(splitGiveaway(7, 1, 'rank'), [7])
  assert.deepEqual(splitGiveaway(5, 5, 'rank'), [1, 1, 1, 1, 1])
})

test('giveaway: sifat berlaku untuk semua kombinasi', () => {
  for (const mode of ['equal', 'rank'] as const) {
    for (const winners of [1, 2, 3, 7, 10, 33, GIVEAWAY_MAX_WINNERS]) {
      for (const total of [winners, winners + 1, winners * 2 + 1, 999, 12_345, GIVEAWAY_MAX_TOTAL]) {
        if (total < winners) continue
        const a = splitGiveaway(total, winners, mode)
        assert.equal(a.length, winners)
        assert.equal(sum(a), total, `${mode} ${total}/${winners}`)
        assert.ok(a.every(x => Number.isInteger(x) && x >= 1))
        for (let i = 1; i < a.length; i++) assert.ok(a[i - 1] >= a[i], `${mode} ${total}/${winners} tidak menurun`)
      }
    }
  }
})

test('giveawayInfo: open yang lewat waktu tampil expired', () => {
  const row = { id: '3', total: '100', winners: 4, mode: 'rank', claimed: 1, status: 'open', expires_at: new Date(1_000) }
  assert.equal(giveawayInfo(row, 500).status, 'open')
  assert.equal(giveawayInfo(row, 1_000).status, 'expired')
  assert.equal(giveawayInfo({ ...row, status: 'done' }, 5_000).status, 'done')
})
