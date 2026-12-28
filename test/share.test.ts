import assert from 'node:assert/strict'
import { test } from 'node:test'
import { profileUrl, shareUrl } from '../src/routes/share.js'

test('tautan lama diteruskan ke website', () => {
  assert.equal(shareUrl('lumos:abc'), 'https://koyami.web.id/s/lumos%3Aabc')
  assert.equal(shareUrl('a/../?x'), 'https://koyami.web.id/s/a%2F..%2F%3Fx')
})

test('tautan profil', () => {
  assert.equal(profileUrl(12), 'https://koyami.web.id/u/12')
})
