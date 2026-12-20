import assert from 'node:assert/strict'
import { test } from 'node:test'
import { CHAT_KEEP, ChatService, cleanChat, extractMentions } from '../src/services/chat.js'

function fakePool() {
  const rows: { id: number; user_id: number; body: string; created_at: Date; reply_to?: number | null; reply_user?: string | null; reply_body?: string | null; reply_user_id?: number | null; sticker_url?: string | null }[] = []
  const users: Record<number, any> = { 1: { username: 'budi', xp: 100, email: 'own@x.id' }, 2: { username: 'andi', display_name: 'Andi S' } }
  const reports = new Set<string>()
  let pin: any = null
  let seq = 0
  let now = 1_700_000_000_000
  const join = (c: any) => ({ id: c.id, body: c.body, sticker_url: c.sticker_url, created_at: c.created_at, reply_to: c.reply_to, reply_user: c.reply_user, reply_body: c.reply_body, reply_uid: c.reply_user_id, uid: c.user_id, username: users[c.user_id].username, email: users[c.user_id].email,
    display_name: users[c.user_id].display_name, xp: users[c.user_id].xp ?? 0, avatar_v: 0 })
  return {
    rows, reports, tick: (ms: number) => (now += ms),
    async query(sql: string, p: any[] = []) {
      if (sql.includes("interval '10 seconds'")) return { rows: [{ n: rows.filter(r => r.user_id === p[0] && r.created_at.getTime() > now - 10_000).length }] }
      if (sql.startsWith('SELECT url FROM stickers')) return { rows: p[0] === 9 ? [{ url: 'https://x.id/s.webp' }] : [] }
      if (sql.startsWith('INSERT INTO chat_messages')) {
        const r = { id: ++seq, user_id: p[0], body: p[1], created_at: new Date(now), reply_to: p[2], reply_user: p[3], reply_body: p[4], reply_user_id: p[5], sticker_url: p[6] }
        rows.push(r)
        return { rows: [{ id: r.id }] }
      }
      if (sql.startsWith('DELETE FROM chat_messages WHERE id <=')) {
        const sorted = [...rows].sort((a, b) => b.id - a.id)
        const cut = sorted[p[0]]
        if (cut) for (let i = rows.length - 1; i >= 0; i--) if (rows[i].id <= cut.id) rows.splice(i, 1)
        return { rows: [] }
      }
      if (sql.startsWith('DELETE FROM chat_messages WHERE id = $1')) {
        const i = rows.findIndex(r => r.id === p[0] && (p[1] || r.user_id === p[2]))
        if (i >= 0) rows.splice(i, 1)
        return { rowCount: i >= 0 ? 1 : 0, rows: [] }
      }
      if (sql.startsWith('INSERT INTO chat_pin')) { pin = { message_id: p[0], body: p[1], sticker_url: p[2], user_id: p[3], user_name: p[4], pinned_at: new Date(now) }; return { rows: [] } }
      if (sql.startsWith('SELECT message_id, body, sticker_url')) return { rows: pin ? [pin] : [] }
      if (sql.startsWith('DELETE FROM chat_pin WHERE id')) { pin = null; return { rows: [] } }
      if (sql.startsWith('DELETE FROM chat_pin WHERE message_id')) { if (pin && pin.message_id === p[0]) pin = null; return { rows: [] } }
      if (sql.includes('lower(username) = ANY')) {
        const names: string[] = p[0]
        return { rows: Object.entries(users).filter(([id, u]) => Number(id) !== p[1] && names.includes(String(u.username).toLowerCase())).map(([id]) => ({ id: Number(id) })) }
      }
      if (sql.startsWith('SELECT 1 FROM chat_messages')) return { rowCount: rows.filter(r => r.id === p[0]).length, rows: [] }
      if (sql.startsWith('INSERT INTO chat_reports')) { reports.add(`${p[0]}:${p[1]}`); return { rows: [] } }
      if (sql.includes('WHERE m.id = $1')) return { rows: rows.filter(r => r.id === p[0]).map(join) }
      if (sql.includes('ORDER BY m.id DESC LIMIT $1')) return { rows: [...rows].sort((a, b) => b.id - a.id).slice(0, p[0]).map(join) }
      throw new Error(`sql tak dikenal: ${sql}`)
    }
  }
}

test('pesan chat: dirapikan, kosong/terlalu panjang ditolak', () => {
  assert.equal(cleanChat('  halo\u0000 \r\n\r\n\r\n\r\ndunia '), 'halo \n\ndunia')
  assert.throws(() => cleanChat('  '), /kosong/)
  assert.throws(() => cleanChat('x'.repeat(501)), /terlalu panjang/)
  assert.equal(cleanChat('x'.repeat(500)).length, 500)
})

test('chat: tabel dipangkas ke CHAT_KEEP pesan terakhir, daftar urut lama → baru', async () => {
  const pool = fakePool()
  const svc = new ChatService(pool as any, ['own@x.id'])
  const total = CHAT_KEEP + 10
  for (let i = 1; i <= total; i++) {
    pool.tick(11_000)
    await svc.add(i % 2 ? 1 : 2, `pesan ${i}`)
    assert.ok(pool.rows.length <= CHAT_KEEP)
  }
  assert.equal(pool.rows.length, CHAT_KEEP)
  const list = await svc.list()
  assert.equal(list.length, CHAT_KEEP)
  assert.equal(list[0].body, 'pesan 11')
  assert.equal(list.at(-1)!.body, `pesan ${total}`)
  assert.equal(list[0].user.username, 'budi')
  assert.equal(list[0].user.isOwner, true)
  assert.equal(list[1].user.displayName, 'Andi S')
})

test('chat: batas kirim 5 pesan / 10 detik per akun', async () => {
  const pool = fakePool()
  const svc = new ChatService(pool as any)
  for (let i = 0; i < 5; i++) await svc.add(2, `x${i}`)
  await assert.rejects(svc.add(2, 'terlalu banyak'), /Terlalu cepat/)
  await svc.add(1, 'akun lain tidak terpengaruh')
})

test('chat: hapus hanya milik sendiri, owner boleh hapus semua', async () => {
  const pool = fakePool()
  const svc = new ChatService(pool as any)
  const a = await svc.add(1, 'punya budi')
  await assert.rejects(svc.remove(2, false, a.id), /tidak ditemukan/)
  await svc.remove(2, true, a.id)
  await assert.rejects(svc.remove(1, false, a.id), /tidak ditemukan/)
})

test('chat: balasan menyimpan kutipan, tetap tampil walau pesan asli dihapus; balas pesan yang tak ada ditolak', async () => {
  const pool = fakePool()
  const svc = new ChatService(pool as any)
  const a = await svc.add(2, 'halo\n\nsemua   apa kabar')
  assert.equal(a.replyTo, null)
  const b = await svc.add(1, 'baik', a.id)
  assert.deepEqual(b.replyTo, { id: a.id, userName: 'Andi S', body: 'halo semua apa kabar', userId: 2 })
  await svc.remove(2, false, a.id)
  const list = await svc.list()
  assert.equal(list[0].replyTo?.body, 'halo semua apa kabar')
  assert.equal(list[0].replyTo?.userId, 2)
  await assert.rejects(svc.add(1, 'balas hantu', 9999), /sudah tidak ada/)
})

test('chat: balasan memicu push ke pemilik pesan, bukan ke diri sendiri dan bukan pesan biasa; gagal kirim tak menggagalkan pesan', async () => {
  const pool = fakePool()
  const calls: any[][] = []
  let fail = false
  const push = { chatReply: async (...a: any[]) => { calls.push(a); if (fail) throw new Error('fcm down'); return true } }
  const svc = new ChatService(pool as any, [], undefined, push)
  const a = await svc.add(2, 'halo semua')
  assert.equal(calls.length, 0)
  const b = await svc.add(1, 'baik\n  kabar', a.id)
  assert.deepEqual(calls, [[2, 'budi', 'baik\n  kabar', b.id]])
  await svc.add(2, 'balas diri sendiri', a.id)
  assert.equal(calls.length, 1)
  fail = true
  const c = await svc.add(1, 'push gagal', a.id)
  assert.equal(c.body, 'push gagal')
  assert.equal(calls.length, 2)
})

test('chat: lapor pesan sekali per pelapor, pesan yang sudah tidak ada ditolak', async () => {
  const pool = fakePool()
  const svc = new ChatService(pool as any)
  const a = await svc.add(1, 'pesan nakal')
  await svc.report(2, a.id)
  await svc.report(2, a.id)
  assert.deepEqual([...pool.reports], [`${a.id}:2`])
  await assert.rejects(svc.report(2, 9999), /tidak ditemukan/)
})

test('chat: stiker tanpa teks boleh, stiker tak dikenal ditolak', async () => {
  const pool = fakePool()
  const svc = new ChatService(pool as any)
  const m = await svc.add(1, '', null, 9)
  assert.equal(m.sticker, 'https://x.id/s.webp')
  assert.equal(m.body, '')
  await assert.rejects(() => svc.add(1, '', null, 8), /Stiker/)
  await assert.rejects(() => svc.add(1, ''), /kosong/)
})

test('chat: hanya owner boleh menyematkan; sematan tetap ada walau pesan terpangkas, hilang bila pesannya dihapus', async () => {
  const pool = fakePool()
  const svc = new ChatService(pool as any)
  const a = await svc.add(2, 'aturan chat: sopan ya')
  assert.equal(await svc.getPin(), null)
  await assert.rejects(svc.pin(2, false, a.id), /owner/)
  await assert.rejects(svc.pin(1, true, 9999), /tidak ditemukan/)
  const p = await svc.pin(1, true, a.id)
  assert.equal(p.messageId, a.id)
  assert.equal(p.body, 'aturan chat: sopan ya')
  assert.equal(p.userName, 'Andi S')
  const b = await svc.add(1, 'pesan lain')
  await svc.pin(1, true, b.id)
  assert.equal((await svc.getPin())?.messageId, b.id)
  await assert.rejects(svc.unpin(false), /owner/)
  await svc.remove(1, true, b.id)
  assert.equal(await svc.getPin(), null)
  await svc.pin(1, true, a.id)
  await svc.unpin(true)
  assert.equal(await svc.getPin(), null)
})

test('chat: extractMentions membaca @username, abaikan email dan duplikat, maks. 5', () => {
  assert.deepEqual(extractMentions('halo @Budi dan @andi, @budi lagi'), ['budi', 'andi'])
  assert.deepEqual(extractMentions('kirim ke a@budi.id atau @@andi atau @ab'), [])
  assert.deepEqual(extractMentions('@aaa @bbb @ccc @ddd @eee @fff'), ['aaa', 'bbb', 'ccc', 'ddd', 'eee'])
})

test('chat: mention mengirim notifikasi ke akun yang disebut, bukan diri sendiri dan bukan yang dibalas', async () => {
  const pool = fakePool()
  const sent: [number, string, string][] = []
  const push = {
    chatReply: async () => true,
    chatMention: async (uid: number, from: string, body: string) => { sent.push([uid, from, body]); return true }
  }
  const svc = new ChatService(pool as any, [], undefined, push as any)
  await svc.add(2, 'hai @andi @budi')
  await new Promise(r => setTimeout(r, 0))
  assert.deepEqual(sent, [[1, 'Andi S', 'hai @andi @budi']])
  sent.length = 0
  pool.tick(11_000)
  const first = await svc.add(1, 'pesan awal')
  await svc.add(2, '@budi balasan', first.id)
  await new Promise(r => setTimeout(r, 0))
  assert.deepEqual(sent, [])
})
