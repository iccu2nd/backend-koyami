import { test } from 'node:test'
import assert from 'node:assert/strict'
import { rejectReason } from '../src/adult/filter.js'
import { parseDetail } from '../src/adult/kanzenin.js'
import { AdultService } from '../src/adult/service.js'

const base = { slug: 'judul', title: 'Judul', synopsis: 'Kisah dua orang dewasa di kantor', genres: ['Drama'], type: 'Manhwa' }

test('filter: lolos hanya bila aman dan lengkap', () => {
  assert.equal(rejectReason(base), null)
  for (const bad of [
    { genres: ['Loli'] }, { genres: ['School Life'] }, { title: 'Guru SMA' }, { slug: 'shota-x' }, { synopsis: 'seorang siswi' },
    { type: 'Doujinshi' }, { type: null }, { genres: [] }
  ]) assert.ok(rejectReason({ ...base, ...bad }), JSON.stringify(bad))
})

test('parser: genre sidebar diabaikan, chapter terurut', () => {
  const d = parseDetail('x', `<h1>X</h1><a href="/genres/loli/">Loli</a><div class="mgen"><a href="/genres/drama/">Drama</a></div>
    <div class="imptdt">Type <a href="#">Manhwa</a></div><a href="/x-chapter-1/">1</a><a href="/x-chapter-2/">2</a>`)
  assert.deepEqual(d.genres, ['Drama'])
  assert.equal(d.type, 'Manhwa')
  assert.deepEqual(d.chapters.map(c => c.id), ['x-chapter-2', 'x-chapter-1'])
})

const pool = (row: object) => ({ query: async () => ({ rows: [row] }) }) as any

test('akses: gratis, toggle mati, atau belum konfirmasi = 404', async () => {
  for (const row of [
    { premium: false, show: true, confirmed: true },
    { premium: true, show: false, confirmed: true },
    { premium: true, show: true, confirmed: false }
  ]) await assert.rejects(new AdultService(pool(row)).assertAccess(1), { status: 404 })
  await new AdultService(pool({ premium: true, show: true, confirmed: true })).assertAccess(1)
})

test('chapter seri terlarang atau chapter asing tidak bisa dibuka', async () => {
  const detail = { slug: 'x', title: 'X', cover: '', synopsis: '', genres: ['Drama'], type: 'Manhwa', chapters: [{ id: 'x-chapter-1', number: '1', title: '' }] }
  const src = (d: object) => ({ list: async () => [], detail: async () => d, images: async () => ['https://a/1.jpg'] }) as any
  await assert.rejects(new AdultService(pool({}), src(detail)).chapter('x', 'lain-chapter-1'), { status: 404 })
  await assert.rejects(new AdultService(pool({}), src({ ...detail, genres: ['Loli'] })).chapter('x', 'x-chapter-1'), { status: 404 })
  assert.equal((await new AdultService(pool({}), src(detail)).chapter('x', 'x-chapter-1')).images.length, 1)
})
