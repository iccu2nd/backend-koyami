import assert from 'node:assert/strict'
import { test } from 'node:test'
import { pageData, parseCards, parseChapter, parseDetail, parseGenres, parseHomeLatest } from '../src/providers/komiku.js'

test('komiku: kartu daftar', () => {
  const [c] = parseCards(`<div class="bge"><div class="bgei"><a href="/manga/abc/"><div class="tpe1_inf"><b>Manhwa</b> Action</div><img data-src="https://t.komiku.org/a.jpg"></a></div>
    <div class="kan"><a href="/manga/abc/"><h3>Abc</h3></a><div class="new1"><a href="/abc-chapter-12/"><span>Terbaru:</span> <span>Chapter 12</span></a></div></div></div>`)
  assert.deepEqual([c.id, c.title, c.type, c.latestChapter], ['komiku:abc', 'Abc', 'manhwa', '12'])
})

test('komiku: detail dan gambar chapter', () => {
  const body = JSON.stringify({ nodes: [null, { data: [{ comic: 1 }, { title: 2 }, 'Abc'] }] })
  const d = parseDetail(pageData(body, 'comic').comic, [{ number: 2, published_at: '2026-12-05T00:00:00.000Z' }, { number: 10.5 }], 'abc')
  assert.deepEqual([d.title, d.chapters[0].id, d.chapters[1].date], ['Abc', 'komiku:abc:abc-chapter-10-5', '2026-12-05T00:00:00.000Z'])
  const c = parseChapter({ chapter: { number: 2, prev: null, next: { number: 3 } }, pages: { pages: [{ src: 'https://x/1.webp' }] } }, 'abc:abc-chapter-2')
  assert.deepEqual([c.images.length, c.prev, c.next], [1, null, 'komiku:abc:abc-chapter-3'])
})

test('komiku: terbaru dari beranda, genre', () => {
  const [c, ...rest] = parseHomeLatest(`<article class="ls2"><h3><a href="/manga/luar/">Luar</a></h3></article><section id="Terbaru"><article class="ls2"><a href="/manga/abc/"><img data-src="/a.jpg" alt="Baca Manhwa Abc"></a><h3><a href="/manga/abc/">Abc</a></h3><a href="/abc-chapter-410-5/">Chapter 410.5</a></article></section>`)
  assert.deepEqual([c.id, c.type, c.latestChapter, rest.length], ['komiku:abc', 'manhwa', '410.5', 0])
  assert.deepEqual(parseGenres('<select name="genre"><option value="">Genre</option><option value="action">Action (4.282)</option><option value="x">X (0)</option></select>'), ['Action'])
})
