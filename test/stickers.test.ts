import assert from 'node:assert/strict'
import { test } from 'node:test'
import { cleanStickerUrl, StickerService, MAX_STICKERS } from '../src/services/stickers.js'

test('URL stiker: hanya https berbentuk domain publik, dinormalkan', () => {
  assert.equal(cleanStickerUrl('  https://media.tenor.com/abc/x.gif  '), 'https://media.tenor.com/abc/x.gif')
  assert.equal(cleanStickerUrl('https://CDN.Example.com/a b'.replace(' ', '%20')), 'https://cdn.example.com/a%20b')
  for (const bad of ['', '   ', 'http://cdn.example.com/a.gif', 'ftp://x.com/a.gif', 'javascript:alert(1)', 'data:image/png;base64,AAAA',
    'https://localhost/a.png', 'https://127.0.0.1/a.png', 'https://[::1]/a.png', 'https://intranet/a.png', 'https://printer.local/a.png',
    'https://user:pw@cdn.example.com/a.png', 'https://cdn.example.com/a b.png', 'bukan url', undefined, 5]) {
    assert.throws(() => cleanStickerUrl(bad), /URL stiker|Host URL stiker|kredensial/, String(bad))
  }
  assert.throws(() => cleanStickerUrl('https://cdn.example.com/' + 'a'.repeat(500)), /terlalu panjang/)
})

function fakePool() {
  const rows: { id: number; url: string; created_by: number }[] = []
  let seq = 0
  let selects = 0
  return {
    rows, get selects() { return selects },
    async query(sql: string, p: any[] = []) {
      if (sql.startsWith('SELECT id, url FROM stickers')) { selects++; return { rows: [...rows].sort((a, b) => b.id - a.id) } }
      if (sql.startsWith('SELECT count(*)')) return { rows: [{ n: rows.length }] }
      if (sql.startsWith('INSERT INTO stickers')) {
        if (rows.some(r => r.url === p[0])) return { rows: [] }
        const r = { id: ++seq, url: p[0], created_by: p[1] }
        rows.push(r)
        return { rows: [{ id: r.id, url: r.url }] }
      }
      if (sql.startsWith('DELETE FROM stickers')) {
        const i = rows.findIndex(r => r.id === p[0])
        if (i >= 0) rows.splice(i, 1)
        return { rowCount: i >= 0 ? 1 : 0, rows: [] }
      }
      throw new Error(`sql tak dikenal: ${sql}`)
    }
  }
}

test('katalog stiker: tambah, duplikat ditolak, terbaru dulu, cache dibuang saat berubah, hapus', async () => {
  const pool = fakePool()
  const svc = new StickerService(pool as any, 60_000)
  const a = await svc.add(1, 'https://cdn.example.com/a.gif')
  const b = await svc.add(1, 'https://cdn.example.com/b.png')
  await assert.rejects(svc.add(1, 'https://cdn.example.com/a.gif'), /sudah ada/)
  await assert.rejects(svc.add(1, 'http://cdn.example.com/c.gif'), /https/)
  assert.deepEqual((await svc.list()).map(s => s.id), [b.id, a.id])
  await svc.list()
  assert.equal(pool.selects, 1) // pembacaan kedua dari cache
  await svc.remove(a.id)
  assert.deepEqual((await svc.list()).map(s => s.id), [b.id])
  assert.equal(pool.selects, 2)
  await assert.rejects(svc.remove(a.id), /tidak ditemukan/)
  assert.ok(MAX_STICKERS >= 100)
})
