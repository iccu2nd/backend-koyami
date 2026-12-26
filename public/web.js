const app = document.getElementById('app')
const store = {
  get(k, d) { try { return JSON.parse(localStorage.getItem(k)) ?? d } catch { return d } },
  set(k, v) { try { localStorage.setItem(k, JSON.stringify(v)) } catch {} }
}
let token = store.get('token', null)
let lib = store.get('lib', {})
let run = 0

const esc = s => String(s ?? '').replace(/[&<>"']/g, c => `&#${c.charCodeAt(0)};`)
const enc = encodeURIComponent

async function api(path, body) {
  const res = await fetch('/v1' + path, {
    method: body ? 'POST' : 'GET',
    headers: { ...(body && { 'content-type': 'application/json' }), ...(token && { authorization: 'Bearer ' + token }) },
    body: body && JSON.stringify(body)
  })
  const json = await res.json().catch(() => ({}))
  if (res.status === 401 && token) logout()
  if (!res.ok) throw new Error(json.error?.message || 'Server tidak bisa dihubungi')
  return json
}

// ===== pustaka =====
function logout() { token = null; lib = {}; store.set('token', null); store.set('lib', {}) }

async function pull() {
  let since = 0, more = true
  while (more && token) {
    const { data } = await api('/library/sync', { since, entries: [] })
    for (const e of data.entries) lib[e.id] = e
    since = data.now; more = data.hasMore
  }
  store.set('lib', lib)
}

async function save(series, patch) {
  const old = lib[series.id] || { id: series.id, bookmarked: false, read: [] }
  const e = lib[series.id] = { ...old, title: series.title, cover: series.cover, ...patch, updatedAt: Date.now() }
  store.set('lib', lib)
  if (token) await api('/library/sync', { since: Date.now(), entries: [e] }).catch(() => {})
}

// ===== tampilan =====
const cards = list => `<div class="grid">${list.map(s => `<a href="#/seri/${enc(s.id)}">
  <img src="${esc(s.cover)}" alt="" loading="lazy" referrerpolicy="no-referrer">
  <b>${esc(s.title)}</b><small>${esc(s.lastChapterNumber ? 'Terakhir ch. ' + s.lastChapterNumber : s.latestChapter || '')}</small></a>`).join('')}</div>`

const avatar = u => u.avatarV ? `<img class="av" src="/v1/users/${u.id}/avatar?v=${u.avatarV}" alt="">` : `<span class="av">${esc((u.displayName || 'P')[0])}</span>`

async function comments(target) {
  const box = document.getElementById('komentar')
  try {
    const { data } = await api(`/comments?target=${enc(target)}&limit=30`)
    if (!box.isConnected) return
    box.innerHTML = `<h2>${data.total} komentar</h2>
      ${token ? '<form class="send"><input name="t" placeholder="Tulis komentar" aria-label="Tulis komentar" maxlength="500" required><button class="primary">Kirim</button></form>' : '<p class="muted"><a href="#/akun">Masuk</a> untuk ikut komentar.</p>'}
      ${data.items.map(c => `<div class="item">${avatar(c.user)}<div><b>${esc(c.user.displayName || 'Pengguna')}</b> <small>Lv ${c.user.level}</small><div>${esc(c.body || '(stiker)')}</div></div></div>`).join('')}`
    const form = box.querySelector('form')
    if (form) form.onsubmit = async e => {
      e.preventDefault()
      form.querySelector('button').disabled = true
      try { await api('/comments', { target, body: form.t.value }); await comments(target) }
      catch (err) { alert(err.message); form.querySelector('button').disabled = false }
    }
  } catch (err) { box.textContent = err.message }
}

const views = {
  async explore(slug, show) {
    const path = slug ? `/browse?genres=${enc(slug)}&sort=popular` : '/browse?sort=popular'
    const [genres, list] = await Promise.all([api('/genres'), api(path)])
    show(`<h1>Explore</h1><div class="chips"><a class="btn ${slug ? '' : 'primary'}" href="#/explore">Semua</a>${genres.data.map(g => `<a class="btn ${g.slug === slug ? 'primary' : ''}" href="#/explore/${enc(g.slug)}">${esc(g.name)}</a>`).join('')}</div>${cards(list.data)}`)
  },

  async ranking(scope, show) {
    const all = scope === 'all'
    const { data } = await api('/xp/leaderboard?limit=50' + (all ? '&scope=all' : ''))
    show(`<h1>Ranking</h1><div class="row"><a class="btn ${all ? '' : 'primary'}" href="#/ranking">Season ini</a><a class="btn ${all ? 'primary' : ''}" href="#/ranking/all">Sepanjang waktu</a></div>
      ${data.me ? `<p class="muted">Peringkatmu: ${data.me.rank}</p>` : ''}
      ${data.items.map(u => `<div class="item"><b class="no">${u.rank}</b>${avatar(u)}<div><b>${esc(u.displayName || 'Pengguna')}</b><br><small>Lv ${u.level}, ${all ? u.xp : u.weekXp} XP</small></div></div>`).join('') || '<p class="muted">Belum ada peringkat.</p>'}`)
  },

  async home(_, show) {
    const [pop, latest] = await Promise.all([api('/popular?limit=12'), api('/latest')])
    if (!show(`<div class="slides">${pop.data.slice(0, 5).map(s => `<a href="#/seri/${enc(s.id)}"><img src="${esc(s.cover)}" alt="" referrerpolicy="no-referrer"><b>${esc(s.title)}</b></a>`).join('')}</div><h2>Populer minggu ini</h2>${cards(pop.data.slice(0, 12))}<h2>Baru diupdate</h2><div id="baru">${cards(latest.data)}</div><div class="row nav"><button id="lagi">Muat lagi</button></div>`)) return
    let page = 1
    const btn = document.getElementById('lagi')
    btn.onclick = async () => {
      btn.disabled = true
      try {
        const next = await api('/latest?page=' + (page + 1))
        page++
        document.getElementById('baru').insertAdjacentHTML('beforeend', cards(next.data))
        btn.textContent = 'Muat lagi'
      } catch { btn.textContent = 'Gagal, coba lagi' }
      btn.disabled = false
    }
  },

  async cari(q, show) {
    const { data } = await api('/search?q=' + enc(q))
    show(`<h2>Hasil untuk "${esc(q)}"</h2>${data.length ? cards(data) : '<p class="muted">Nggak ketemu. Coba judul lain atau judul Inggrisnya.</p>'}`)
  },

  async seri(id, show) {
    const { data: s } = await api('/series/' + enc(id))
    s.id = id
    const e = lib[id]
    const chapters = s.chapters || []
    const start = e?.lastChapterId || chapters.at(-1)?.id
    if (!show(`<div class="hero"><img src="${esc(s.cover)}" alt="" referrerpolicy="no-referrer"><div>
      <h1>${esc(s.title)}</h1><div class="muted">${esc([s.author, s.status, s.type].filter(Boolean).join(', '))}</div>
      <div class="row">${start ? `<a class="btn primary" href="#/baca/${enc(start)}/${enc(id)}">${e?.lastChapterId ? 'Lanjut baca' : 'Mulai baca'}</a>` : ''}
      <button id="simpan">${e?.bookmarked ? 'Hapus dari pustaka' : 'Simpan ke pustaka'}</button></div></div></div>
      <p>${esc(s.synopsis)}</p><h2>${chapters.length} chapter</h2>
      <div class="chapters">${chapters.map(c => `<a class="${e?.read?.includes(c.id) ? 'read' : ''}" href="#/baca/${enc(c.id)}/${enc(id)}"><span>Chapter ${esc(c.number)}</span><small>${c.date ? new Date(c.date).toLocaleDateString('id-ID') : ''}</small></a>`).join('')}</div><section id="komentar"></section>`)) return
    comments('s:' + id)
    document.getElementById('simpan').onclick = async ev => {
      const on = !lib[id]?.bookmarked
      ev.target.textContent = on ? 'Hapus dari pustaka' : 'Simpan ke pustaka'
      await save(s, { bookmarked: on })
    }
  },

  async baca(id, show, sid) {
    const { data: c } = await api('/chapters/' + enc(id))
    const link = (to, label) => to ? `<a class="btn" href="#/baca/${enc(to)}/${enc(sid)}">${label}</a>` : ''
    const nav = `<div class="row nav">${link(c.prev, 'Sebelumnya')}<a class="btn" href="#/seri/${enc(sid)}">Daftar chapter</a>${link(c.next, 'Berikutnya')}</div>`
    if (!show(`${nav}<div class="pages">${c.images.map((u, i) => `<img data-n="${i}" src="${esc(u)}" alt="Halaman ${i + 1}" loading="${i < 3 ? 'eager' : 'lazy'}" referrerpolicy="no-referrer">`).join('')}</div>${nav}<section id="komentar"></section>`)) return
    comments('c:' + id)
    for (const img of app.querySelectorAll('.pages img')) {
      img.onload = () => img.classList.add('ok')
      img.onerror = () => { img.onerror = null; img.src = `/v1/web/img/${enc(id)}/${img.dataset.n}` }
    }
    const { data: s } = await api('/series/' + enc(sid))
    s.id = sid
    await save(s, { lastChapterId: id, lastChapterNumber: c.number, readAt: Date.now(), read: [...new Set([...(lib[sid]?.read || []), id])] })
  },

  async pustaka(_, show) {
    await pull().catch(() => {})
    const all = Object.values(lib).sort((a, b) => b.updatedAt - a.updatedAt)
    const saved = all.filter(e => e.bookmarked), history = all.filter(e => e.lastChapterId)
    show(`<h2>Disimpan</h2>${saved.length ? cards(saved) : '<p class="muted">Belum ada. Buka komik lalu tekan "Simpan ke pustaka".</p>'}<h2>Riwayat baca</h2>${history.length ? cards(history) : '<p class="muted">Belum ada chapter yang dibaca.</p>'}`)
  },

  async akun(_, show) {
    if (token) {
      const { data: u } = await api('/auth/me')
      if (show(`<div class="profile">${avatar(u)}<div><h1>${esc(u.displayName || 'Pengguna')}</h1><small>Lv ${u.level ?? 1}</small></div></div><p>${esc(u.bio)}</p><div class="chapters"><a href="#/pustaka">Pustaka dan riwayat</a><a href="#/ranking">Ranking</a></div><div class="row"><button id="keluar">Keluar</button></div>`)) document.getElementById('keluar').onclick = () => { logout(); route() }
      return
    }
    const { data } = await api('/auth/config')
    if (!show('<h1>Masuk</h1><p class="muted">Pakai akun Google yang sama dengan di aplikasi supaya pustaka tersambung.</p><div id="google"></div>')) return
    if (!data.google) { document.getElementById('google').textContent = 'Login Google belum diaktifkan di server.'; return }
    const init = () => {
      const box = document.getElementById('google')
      if (!box) return
      google.accounts.id.initialize({ client_id: data.google, callback: login })
      google.accounts.id.renderButton(box, { theme: 'filled_black', shape: 'pill' })
    }
    if (window.google) return init()
    const sc = document.createElement('script')
    sc.src = 'https://accounts.google.com/gsi/client'; sc.onload = init
    document.head.append(sc)
  }
}

async function login({ credential }) {
  try {
    const { data } = await api('/auth/google', { idToken: credential })
    const guest = Object.values(lib)
    token = data.token; store.set('token', token); lib = {}
    await pull()
    for (const g of guest) {
      const cur = lib[g.id]
      await save(g, { ...g, bookmarked: g.bookmarked || !!cur?.bookmarked, folder: cur?.folder ?? null, read: [...new Set([...(cur?.read || []), ...g.read])] })
    }
    location.hash = '#/pustaka'
  } catch (err) { alert(err.message) }
}

async function route() {
  const mine = ++run
  const [, name = '', a = '', b = ''] = location.hash.split('/')
  const view = views[name] || views.home
  const show = html => mine === run && (app.innerHTML = html, true)
  for (const link of document.querySelectorAll('#nav a')) link.classList.toggle('on', link.dataset.v === (views[name] ? name : 'home'))
  document.body.classList.toggle('reading', name === 'baca')
  show('<p class="muted">Memuat...</p>')
  scrollTo(0, 0)
  try { await view(decodeURIComponent(a), show, decodeURIComponent(b)) } catch (err) {
    if (show(`<p>${esc(err.message)}</p><button id="ulang">Coba lagi</button>`)) document.getElementById('ulang').onclick = route
  }
}

document.getElementById('cari').onsubmit = e => {
  e.preventDefault()
  const q = e.target.q.value.trim()
  if (q) location.hash = '#/cari/' + enc(q)
}
addEventListener('hashchange', route)
if (token) pull().catch(() => {}).then(route); else route()
