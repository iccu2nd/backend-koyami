import assert from 'node:assert/strict'
import { test } from 'node:test'
import { directPreview, FriendService } from '../src/services/friends.js'

interface Row { id: number; sender: number; receiver: number; body: string; sticker_url: string | null; reply_to: number | null; reply_sender: number | null; reply_body: string | null; reply_sticker: string | null }

function fakePool(friends = true) {
  const rows: Row[] = []
  let seq = 0
  return {
    rows,
    async query(sql: string, p: any[] = []) {
      if (sql.startsWith('SELECT 1 FROM friendships')) return { rows: friends ? [{}] : [] }
      if (sql.startsWith('SELECT url FROM stickers')) return { rows: p[0] === 9 ? [{ url: 'https://x.id/s.webp' }] : [] }
      if (sql.startsWith('SELECT id, sender, body, sticker_url FROM direct_messages')) {
        const r = rows.find(x => x.id === p[0])
        return { rows: r ? [r] : [] }
      }
      if (sql.startsWith('INSERT INTO direct_messages')) {
        rows.push({ id: ++seq, sender: p[0], receiver: p[1], body: p[2], sticker_url: p[3], reply_to: p[4], reply_sender: p[5], reply_body: p[6], reply_sticker: p[7] })
        return { rows: [{ id: seq, created_at: new Date(1_700_000_000_000) }] }
      }
      if (sql.startsWith('SELECT username, display_name FROM users')) return { rows: [p[0] === 1 ? { username: 'budi', display_name: 'Budi S' } : { username: 'andi', display_name: '' }] }
      throw new Error(`sql tak dikenal: ${sql}`)
    }
  }
}

function recorder() {
  const sent: { to: number; from: number; name: string; body: string; msgId: number }[] = []
  return {
    sent,
    notifier: {
      friendRequest: async () => true,
      directMessage: async (to: number, from: number, name: string, body: string, msgId: number) => { sent.push({ to, from, name, body, msgId }); return true }
    }
  }
}

const flush = () => new Promise(r => setImmediate(r))

test('chat pribadi: balasan menyimpan kutipan dan dikembalikan ke pengirim', async () => {
  const pool = fakePool()
  const svc = new FriendService(pool as any)
  const first = await svc.send(2, 1, 'halo budi')
  const re = await svc.send(1, 2, 'halo juga', null, first.id)
  assert.equal(re.replyTo?.id, first.id)
  assert.equal(re.replyTo?.body, 'halo budi')
  assert.equal(re.replyTo?.mine, false)
  const mine = await svc.send(2, 1, 'oke', null, first.id)
  assert.equal(mine.replyTo?.mine, true)
})

test('chat pribadi: membalas pesan yang tidak ada ditolak', async () => {
  const svc = new FriendService(fakePool() as any)
  await assert.rejects(() => svc.send(1, 2, 'x', null, 999), /sudah tidak ada/)
})

test('chat pribadi: hanya sesama teman', async () => {
  const svc = new FriendService(fakePool(false) as any)
  await assert.rejects(() => svc.send(1, 2, 'x'), /sesama teman/)
})

test('chat pribadi: penerima dapat push berisi nama pengirim dan cuplikan', async () => {
  const { sent, notifier } = recorder()
  const svc = new FriendService(fakePool() as any, notifier)
  const m = await svc.send(1, 2, 'ayo baca bareng')
  await flush()
  assert.deepEqual(sent, [{ to: 2, from: 1, name: 'Budi S', body: 'ayo baca bareng', msgId: m.id }])
})

test('chat pribadi: stiker dan kartu komik diberi teks biasa di push', async () => {
  const { sent, notifier } = recorder()
  const svc = new FriendService(fakePool() as any, notifier)
  await svc.send(1, 2, '', 9)
  await svc.send(1, 2, 'koyami://komik?id=a%3Ab&p=a&t=Judul')
  await flush()
  assert.deepEqual(sent.map(s => s.body), ['Stiker', 'Membagikan sebuah komik'])
  assert.equal(directPreview('  hai ', null), 'hai')
})

test('chat pribadi: push gagal tidak menggagalkan pengiriman', async () => {
  const svc = new FriendService(fakePool() as any, { friendRequest: async () => true, directMessage: async () => { throw new Error('fcm down') } })
  const m = await svc.send(1, 2, 'tetap terkirim')
  await flush()
  assert.equal(m.body, 'tetap terkirim')
})

test('chat pribadi: reaksi dihitung per sudut pandang dan dikirim ke lawan chat', async () => {
  const events: any[] = []
  const stored: Record<string, string> = { '2': '❤️' }
  const pool = {
    async query(sql: string, p: any[] = []) {
      if (sql.startsWith('SELECT 1 FROM friendships')) return { rows: [{}] }
      if (sql.startsWith('UPDATE direct_messages')) {
        if (p[1]) stored[p[2]] = p[1]
        else delete stored[p[2]]
        return { rows: [{ reactions: { ...stored } }] }
      }
      throw new Error(`sql tak dikenal: ${sql}`)
    }
  }
  const svc = new FriendService(pool as any, undefined, { emit: (to: number, ev: any) => events.push({ to, ev }) } as any)
  assert.deepEqual(await svc.react(1, 2, 5, '❤️'), [{ emoji: '❤️', count: 2, mine: true }])
  assert.deepEqual(events[0], { to: 2, ev: { t: 'react', from: 1, id: 5, reactions: [{ emoji: '❤️', count: 2, mine: true }] } })
  assert.deepEqual(await svc.react(1, 2, 5, ''), [{ emoji: '❤️', count: 1, mine: false }])
  await assert.rejects(() => svc.react(1, 2, 5, 'abc'), /satu emoji/)
})
