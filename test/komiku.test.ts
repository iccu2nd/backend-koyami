import assert from 'node:assert/strict'
import { test } from 'node:test'
import { parseAuthor, parseCards, parseChapter, parseDetail, parseGenres, parseHomeLatest } from '../src/providers/komiku.js'

test('komiku: kartu daftar', () => {
  const [c] = parseCards(`<div class="bge"><div class="bgei"><a href="/manga/abc/"><div class="tpe1_inf"><b>Manhwa</b> Action</div><img data-src="https://t.komiku.org/a.jpg"></a></div>
    <div class="kan"><a href="/manga/abc/"><h3>Abc</h3></a><div class="new1"><a href="/abc-chapter-12/"><span>Terbaru:</span> <span>Chapter 12</span></a></div></div></div>`)
  assert.deepEqual([c.id, c.title, c.type, c.latestChapter], ['komiku:abc', 'Abc', 'manhwa', '12'])
})

test('komiku: detail dan gambar chapter', () => {
  const d = parseDetail(`<div id="Judul"><h1>Komik Abc</h1></div><table id="Daftar_Chapter"><tr itemprop="itemListElement"><td><a itemprop="url" href="/abc-chapter-2/"><span>Chapter 2</span></a></td><td class="tanggalseries">05/12/2026</td></tr></table>`, 'abc')
  assert.equal(d.title, 'Abc')
  assert.equal(d.chapters[0].id, 'komiku:abc:abc-chapter-2')
  assert.equal(d.chapters[0].date, '2026-12-05T00:00:00.000Z')
  const c = parseChapter(`<div id="Baca_Komik"><img src="https://img.komiku.org/upload/1.webp"></div><a class="next" href="/abc-chapter-3/">n</a>`, 'abc:abc-chapter-2')
  assert.equal(c.images.length, 1)
  assert.equal(c.next, 'komiku:abc:abc-chapter-3')
})

test('komiku: penulis dari schema.org', () => {
  assert.equal(parseAuthor('<span itemprop="author" itemscope itemtype="https://schema.org/Organization"><meta itemprop="name" content="Masakuni Iezumi"></span>'), 'Masakuni Iezumi')
})

test('komiku: terbaru dari beranda, genre', () => {
  const [c, ...rest] = parseHomeLatest(`<article class="ls2"><h3><a href="/manga/luar/">Luar</a></h3></article><section id="Terbaru"><article class="ls2"><a href="/manga/abc/"><img data-src="/a.jpg" alt="Baca Manhwa Abc"></a><h3><a href="/manga/abc/">Abc</a></h3><a href="/abc-chapter-410-5/">Chapter 410.5</a></article></section>`)
  assert.deepEqual([c.id, c.type, c.latestChapter, rest.length], ['komiku:abc', 'manhwa', '410.5', 0])
  assert.deepEqual(parseGenres('<select name="genre"><option value="">Genre</option><option value="action">Action (4.282)</option><option value="x">X (0)</option></select>'), ['Action'])
})
