/** Luvyaa: HTML tiruan mengikuti selector tema MangaReader yang dipakai scraper asli; fetch ter-mock. */
import assert from 'node:assert/strict'
import { afterEach, describe, it } from 'node:test'
import { createLuvyaa, parseDate, session } from '../src/providers/luvyaa.js'
import { mockFetch } from './helpers.js'

const B = 'https://v6.luvyaa.co'
const card = (slug: string, title: string, extra = '') =>
  `<div class="bs"><div class="bsx"><a href="${B}/${slug}/" title="${title}" itemprop="url"><div class="limit">${extra}<img src="data:image/gif;base64,AAAA" data-src="${B}/wp-content/uploads/${slug}.jpg" class="ts-post-image"></div>` +
  `<div class="bigor"><div class="tt">${title}</div><div class="adds"><div class="epxs">Chapter 32</div><div class="rt"><div class="numscore">7.8</div></div></div></div></a></div></div>`

const listing = `<html><div class="listupd">${card('solo-spell-caster', 'Solo Spell Caster', '<span class="type Manhwa">Manhwa</span><div class="status Completed"><i>Completed</i></div>')}${card('solo-swordmaster', 'Solo Swordmaster')}${card('solo-spell-caster', 'dup')}
  <div class="bs"><div class="bsx"><a href="${B}/solo-spell-caster-chapter-3/" title="x"><div class="tt">chapter link</div></a></div></div></div>
  <div class="serieslist pop"><a href="${B}/sidebar-series/">Sidebar</a></div></html>`

const filterForm = `<form><ul class="genrez"><li><input type="checkbox" id="genre-action" name="genre[]" value="action"><label for="genre-action">Action</label></li>
  <li><input type="checkbox" id="genre-martial" name="genre[]" value="martial-arts"><label for="genre-martial">Martial Arts</label></li></ul></form>`

const detailHtml = `<html><head><meta property="og:image" content="${B}/wp-content/uploads/og.jpg"></head><body>
  <h1 class="entry-title" itemprop="name">Solo Spell Caster &#8211; Luvyaa</h1>
  <div class="thumb" itemprop="image"><img src="${B}/wp-content/uploads/cover.jpg" class="wp-post-image"></div>
  <div class="rating"><div class="num" itemprop="ratingValue">7.47</div></div>
  <div class="tsinfo"><div class="imptdt">Status <i>Completed</i></div><div class="imptdt">Type <a href="${B}/manga/?type=manhwa">Manhwa</a></div></div>
  <div class="fmed"><b>Released</b><span>2020</span></div><div class="fmed"><b>Author</b><span>Chungcho</span></div><div class="fmed"><b>Artist</b><span>Minchoba</span></div>
  <span class="mgen"><a href="${B}/genres/action/">Action</a> <a href="${B}/genres/sci-fi/">Sci-fi</a></span>
  <div class="entry-content entry-content-single" itemprop="description"><p>Pegawai biasa Park Do-hyuk.</p><p>Paragraf kedua.</p></div>
  <div id="chapterlist"><ul class="clstyle">
   <li data-num="32"><div class="chbox"><div class="eph-num"><a href="${B}/solo-spell-caster-chapter-32/"><span class="chapternum">Chapter 32</span><span class="chapterdate">13/11/2026</span></a></div></div></li>
   <li data-num="1"><div class="chbox"><div class="eph-num"><a href="${B}/solo-spell-caster-chapter-1/"><span class="chapternum">Chapter 1 - Awal</span><span class="chapterdate">November 3, 2026</span></a></div></div></li>
   <li data-num="12-5"><div class="chbox"><div class="eph-num"><a href="${B}/solo-spell-caster-chapter-12-5/"><span class="chapternum">Chapter 12.5</span><span class="chapterdate">01/12/2099</span></a></div></div></li>
  </ul></div></body></html>`

const tsPage = (prev: string, next: string) => `<html><body><div id="readerarea"><img src="${B}/wp-content/uploads/only-first.jpg"></div>
  <script>ts_reader.run({"post_id":1,"sources":[{"source":"Server 1","images":["https://img1.cdn-nyaa.link/i/808610C32/01.webp?v=1","https:\\/\\/img1.cdn-nyaa.link\\/i\\/808610C32\\/02.webp?v=1","https://img1.cdn-nyaa.link/i/808610C32/logo.png"]}],"lang":"id","prevUrl":"${prev}","nextUrl":"${next}","note":"a } brace { in string"});</script></body></html>`

afterEach(() => {
  session.opts.solverUrl = ''
  session.reset()
})

describe('luvyaa', () => {
  it('search: kartu .bs diparse (judul, cover lazy, tipe, status, chapter terbaru, skor); duplikat, link chapter & sidebar dibuang', async () => {
    const m = mockFetch({ '/?s=solo': () => ({ text: listing }) })
    try {
      const r = await createLuvyaa().search('solo', { page: 1, limit: 10 })
      assert.deepEqual(r.map(x => x.id), ['luvyaa:solo-spell-caster', 'luvyaa:solo-swordmaster'])
      assert.deepEqual([r[0].title, r[0].cover, r[0].type, r[0].status, r[0].latestChapter, r[0].rating], ['Solo Spell Caster', `${B}/wp-content/uploads/solo-spell-caster.jpg`, 'manhwa', 'completed', '32', 7.8])
      await createLuvyaa().search('solo', { page: 2, limit: 10 })
      assert.ok(m.calls[1].startsWith(`${B}/page/2/?s=solo`))
    } finally { m.restore() }
  })

  it('latest/catalog/browse: URL mengikuti form filter /manga/ (genre[], status, type, order, page); halaman habis (404) = kosong', async () => {
    const m = mockFetch({
      '/manga/page/9/': () => ({ status: 404, text: 'nf' }),
      'order=popular': () => ({ text: listing }),
      '/manga/?': () => ({ text: listing }),
      '/manga/': () => ({ text: filterForm })
    })
    try {
      const a = createLuvyaa()
      assert.equal((await a.latest({ page: 1, limit: 20 })).length, 2)
      assert.ok(m.calls[0].endsWith('/manga/?order=update'))
      assert.deepEqual(await a.catalog!({ page: 9, size: 50 }), [])
      assert.deepEqual(await a.listGenres!(), ['Action', 'Martial Arts'])
      const rows = await a.browse!({ page: 3, sort: 'popular', genre: 'martial-arts', type: 'manhwa', status: 'completed' })
      const u = decodeURIComponent(m.calls.at(-1)!)
      assert.ok(u.includes('/manga/page/3/?') && u.includes('genre[]=martial-arts') && u.includes('status=completed') && u.includes('type=manhwa') && u.includes('order=popular'), u)
      assert.ok(rows.every(r => r.type === 'manhwa' && r.status === 'completed' && r.genres[0] === 'Martial Arts'))
      assert.deepEqual(await a.browse!({ page: 1, sort: 'latest', genre: 'tidak-ada' }), [])
    } finally { m.restore() }
  })

  it('detail: metadata (.imptdt/.fmed), genre, sinopsis, rating & chapter (data-num, tanggal dd/mm/yyyy, tanggal masa depan dibuang)', async () => {
    const m = mockFetch({ '/solo-spell-caster/': () => ({ text: detailHtml }) })
    try {
      const d = await createLuvyaa().detail('solo-spell-caster')
      assert.equal(d.id, 'luvyaa:solo-spell-caster')
      assert.equal(d.title, 'Solo Spell Caster')
      assert.deepEqual([d.type, d.status, d.author, d.artist, d.year, d.rating, d.cover], ['manhwa', 'completed', 'Chungcho', 'Minchoba', 2020, 7.47, `${B}/wp-content/uploads/cover.jpg`])
      assert.deepEqual(d.genres, ['Action', 'Sci-fi'])
      assert.equal(d.synopsis, 'Pegawai biasa Park Do-hyuk.\nParagraf kedua.')
      assert.deepEqual(d.chapters.map(c => [c.id, c.number, c.title, c.date]), [
        ['luvyaa:solo-spell-caster:solo-spell-caster-chapter-32', '32', '', '2026-11-13T00:00:00.000Z'],
        ['luvyaa:solo-spell-caster:solo-spell-caster-chapter-12-5', '12.5', '', null],
        ['luvyaa:solo-spell-caster:solo-spell-caster-chapter-1', '1', 'Awal', '2026-11-03T00:00:00.000Z']
      ])
      assert.equal(d.latestChapter, '32')
    } finally { m.restore() }
  })

  it('chapter: gambar dari ts_reader (JSON bersarang, \\/ di-unescape, logo dibuang); prev/next hanya chapter seri yang sama (bukan "#" / beranda)', async () => {
    const m = mockFetch({ '/solo-spell-caster-chapter-32/': () => ({ text: tsPage(`${B}/`, `${B}/solo-spell-caster-chapter-33/`) }) })
    try {
      const c = await createLuvyaa().chapter('solo-spell-caster:solo-spell-caster-chapter-32')
      assert.deepEqual(c.images, ['https://img1.cdn-nyaa.link/i/808610C32/01.webp?v=1', 'https://img1.cdn-nyaa.link/i/808610C32/02.webp?v=1'])
      assert.equal(c.id, 'luvyaa:solo-spell-caster:solo-spell-caster-chapter-32')
      assert.equal(c.seriesId, 'luvyaa:solo-spell-caster')
      assert.equal(c.number, '32')
      assert.equal(c.prev, null)
      assert.equal(c.next, 'luvyaa:solo-spell-caster:solo-spell-caster-chapter-33')
      assert.equal(c.imageHeaders.referer, `${B}/`)
    } finally { m.restore() }
  })

  it('chapter: tanpa ts_reader -> #readerarea (lazy-load), prev/next dari tombol', async () => {
    const html = `<div id="readerarea"><img data-src="https://img1.cdn-nyaa.link/i/x/01.webp" src="data:image/gif;base64,AA"><img src="https://img1.cdn-nyaa.link/i/x/02.webp"></div>
      <div class="chnav"><a class="ch-prev-btn" href="${B}/solo-spell-caster-chapter-31/">Prev</a><a class="ch-next-btn" href="#/next/">Next</a></div>`
    const m = mockFetch({ '/solo-spell-caster-chapter-32/': () => ({ text: html }) })
    try {
      const c = await createLuvyaa().chapter('solo-spell-caster:solo-spell-caster-chapter-32')
      assert.deepEqual(c.images, ['https://img1.cdn-nyaa.link/i/x/01.webp', 'https://img1.cdn-nyaa.link/i/x/02.webp'])
      assert.equal(c.prev, 'luvyaa:solo-spell-caster:solo-spell-caster-chapter-31')
      assert.equal(c.next, null)
    } finally { m.restore() }
  })

  it('parseDate: dd/mm/yyyy, nama bulan (Inggris/Indonesia), relatif, ISO; masa depan & sampah = null', () => {
    const now = Date.parse('2026-11-30T05:00:00Z')
    assert.equal(parseDate('13/11/2026', now), '2026-11-13T00:00:00.000Z')
    assert.equal(parseDate('11/13/2026', now), '2026-11-13T00:00:00.000Z')
    assert.equal(parseDate('November 13, 2026', now), '2026-11-13T00:00:00.000Z')
    assert.equal(parseDate('3 Agustus 2026', now), '2026-08-03T00:00:00.000Z')
    assert.equal(parseDate('2 hari lalu', now), '2026-11-28T00:00:00.000Z')
    assert.equal(parseDate('2026-11-13T10:00:00Z', now), '2026-11-13T10:00:00.000Z')
    assert.equal(parseDate('01/12/2099', now), null)
    assert.equal(parseDate('xyz', now), null)
  })
})

describe('luvyaa: tantangan Cloudflare', () => {
  const challenge = '<html><title>Just a moment...</title><script src="/cdn-cgi/challenge-platform/h/b"></script></html>'
  const solved = (html: string) => ({ status: 'ok', solution: { status: 200, response: html, userAgent: 'SolverUA/1.0', cookies: [{ name: 'cf_clearance', value: 'TOKEN123' }, { name: '__cf_bm', value: 'bm' }] } })

  /** fetch ter-mock yang melihat header/body: tantangan sampai cookie cf_clearance dikirim. */
  function fake(opts: { acceptCookie: boolean; solverOk?: boolean }) {
    const original = globalThis.fetch
    const log: { url: string; cookie?: string; ua?: string }[] = []
    globalThis.fetch = (async (input: any, init: any = {}) => {
      const url = String(input)
      const h = (init.headers ?? {}) as Record<string, string>
      log.push({ url, cookie: h.cookie, ua: h['user-agent'] })
      if (url === 'http://solver:8191/v1') {
        if (opts.solverOk === false) return new Response(JSON.stringify({ status: 'error', message: 'Timeout' }), { status: 500 })
        return new Response(JSON.stringify(solved(listing)), { status: 200 })
      }
      if (opts.acceptCookie && h.cookie?.includes('cf_clearance=TOKEN123')) return new Response(listing, { status: 200 })
      return new Response(challenge, { status: 403, headers: { 'cf-mitigated': 'challenge', server: 'cloudflare' } })
    }) as typeof fetch
    return { log, restore: () => void (globalThis.fetch = original) }
  }

  it('tanpa solver & cookie: error jelas yang menyebut env yang harus diisi', async () => {
    const f = fake({ acceptCookie: false })
    try {
      await assert.rejects(createLuvyaa().latest({ page: 1, limit: 10 }), (e: any) => e.status === 502 && /LUVYAA_SOLVER_URL/.test(e.message) && /Cloudflare/.test(e.message))
    } finally { f.restore() }
  })

  it('solver membuka tantangan SEKALI (walau banyak request bersamaan), lalu cookie + UA solver dipakai langsung', async () => {
    session.opts.solverUrl = 'http://solver:8191'
    const f = fake({ acceptCookie: true })
    try {
      const a = createLuvyaa()
      const rows = await Promise.all([a.latest({ page: 1, limit: 10 }), a.search('solo', { page: 1, limit: 10 }), a.latest({ page: 1, limit: 10 })])
      assert.ok(rows.every(r => r.length === 2))
      assert.equal(f.log.filter(x => x.url.endsWith(':8191/v1')).length, 1)
      await a.latest({ page: 1, limit: 10 })
      const last = f.log.at(-1)!
      assert.ok(last.cookie?.includes('cf_clearance=TOKEN123') && last.ua === 'SolverUA/1.0')
      assert.equal(a.imageHeaders()['user-agent'], 'SolverUA/1.0')
      assert.equal(f.log.filter(x => x.url.endsWith(':8191/v1')).length, 1)
    } finally { f.restore() }
  })

  it('cookie tetap ditolak (terikat IP/TLS) -> pakai HTML dari solver & tetap di mode solver', async () => {
    session.opts.solverUrl = 'http://solver:8191'
    const f = fake({ acceptCookie: false })
    try {
      const a = createLuvyaa()
      assert.equal((await a.latest({ page: 1, limit: 10 })).length, 2)
      const before = f.log.length
      assert.equal((await a.latest({ page: 1, limit: 10 })).length, 2)
      assert.deepEqual(f.log.slice(before).map(x => x.url), ['http://solver:8191/v1']) // langsung solver, tanpa percobaan langsung
    } finally { f.restore() }
  })

  it('solver gagal -> 502 jelas; percobaan berikutnya ditahan sebentar (tidak menghujani solver)', async () => {
    session.opts.solverUrl = 'http://solver:8191'
    const f = fake({ acceptCookie: false, solverOk: false })
    try {
      const a = createLuvyaa()
      await assert.rejects(a.latest({ page: 1, limit: 10 }), /solver Cloudflare gagal/)
      const calls = f.log.filter(x => x.url.endsWith(':8191/v1')).length
      await assert.rejects(a.latest({ page: 1, limit: 10 }), /baru saja gagal/)
      assert.equal(f.log.filter(x => x.url.endsWith(':8191/v1')).length, calls)
    } finally { f.restore() }
  })

  it('cookie statis dari env dipakai tanpa solver', async () => {
    session.opts.cookie = 'cf_clearance=TOKEN123'
    session.opts.ua = 'BrowserUA'
    session.reset()
    const f = fake({ acceptCookie: true })
    try {
      assert.equal((await createLuvyaa().latest({ page: 1, limit: 10 })).length, 2)
      assert.equal(f.log[0].ua, 'BrowserUA')
    } finally {
      f.restore()
      session.opts.cookie = ''
      session.opts.ua = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36'
    }
  })
})
