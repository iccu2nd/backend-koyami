import test from 'node:test'
import assert from 'node:assert'
import { ShopService } from '../src/services/shop.js'
test('beli pakai diamond tidak menyentuh coins', async () => {
  const u = { coins: 5000, diamonds: 1400, owned: [] as string[] }
  const sqls: string[] = []
  const q = async (sql: string, p: any[] = []) => {
    sqls.push(sql)
    if (/SELECT coins, premium/.test(sql)) return { rows: [{ coins: u.coins, diamonds: u.diamonds, premium: false, owned_styles: u.owned, prem: true }] }
    if (/FROM shop_items/.test(sql)) return { rows: [{ id: 'frame_venom', kind: 'frame', name: 'Venom', price: 1000, payload: { id: 'venom' }, currency: 'diamonds' }] }
    if (/SELECT diamonds FROM users/.test(sql)) return { rows: [{ diamonds: u.diamonds }] }
    if (/INSERT INTO diamond_transactions/.test(sql)) return { rows: [{ id: 1 }] }
    if (/UPDATE users SET diamonds/.test(sql)) u.diamonds = p[1]
    if (/array_append/.test(sql)) u.owned.push(p[1])
    return { rows: [] }
  }
  const shop = new ShopService({ connect: async () => ({ query: q, release() {} }), query: q } as any)
  const r = await shop.buy(1, 'frame_venom')
  assert.deepEqual([u.coins, u.diamonds, r.balance, r.item.price], [5000, 400, 5000, 1000])
  await assert.rejects(shop.buy(1, 'frame_venom'))
  u.owned.length = 0
  await assert.rejects(shop.buy(1, 'frame_venom'), (e: any) => e.code === 'INSUFFICIENT_DIAMONDS')
})
