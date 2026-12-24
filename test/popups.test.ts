import assert from 'node:assert/strict'
import { describe, it } from 'node:test'
import type { Pool } from 'pg'
import { PopupRepo } from '../src/services/popups.js'

function fakePool(reply: { rows?: Record<string, unknown>[]; rowCount?: number | null } = {}) {
  const calls: { sql: string; params: unknown[] }[] = []
  const pool = {
    query: async (sql: string, params: unknown[] = []) => {
      calls.push({ sql, params })
      return { rows: reply.rows ?? [], rowCount: reply.rowCount ?? null }
    }
  } as unknown as Pool
  return { pool, calls }
}

describe('PopupRepo', () => {
  it('active: hanya yang aktif & belum kedaluwarsa, memetakan baris', async () => {
    const { pool, calls } = fakePool({
      rows: [{ id: '4', title: 'Global Chat', body: null, image_url: null, button_text: 'Tutup', button_url: null, repeat: true, created_at: '2026-01-01T00:00:00Z' }]
    })
    const out = await new PopupRepo(pool).active(3)
    assert.deepEqual(out, [
      { id: 4, title: 'Global Chat', body: '', imageUrl: null, buttonText: 'Tutup', buttonUrl: null, repeat: true, createdAt: Date.parse('2026-01-01T00:00:00Z'), expiresAt: null }
    ])
    assert.deepEqual(calls[0].params, [3])
    assert.match(calls[0].sql, /active/)
    assert.match(calls[0].sql, /expires_at/)
  })

  it('create: merapikan spasi, field kosong jadi null, repeat default false', async () => {
    const { pool, calls } = fakePool({ rows: [{ id: 1, title: 'Judul', body: '' }] })
    const out = await new PopupRepo(pool).create({ title: '  Judul  ', buttonText: '   ', imageUrl: ' https://x.id/a.png ' })
    assert.deepEqual(calls[0].params, ['Judul', '', 'https://x.id/a.png', null, null, false, null])
    assert.equal(out.id, 1)
  })

  it('remove: true bila ada baris terhapus', async () => {
    assert.equal(await new PopupRepo(fakePool({ rowCount: 1 }).pool).remove(1), true)
    assert.equal(await new PopupRepo(fakePool({ rowCount: 0 }).pool).remove(1), false)
  })
})
