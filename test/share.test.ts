import assert from 'node:assert/strict'
import { test } from 'node:test'
import { sharePage } from '../src/routes/share.js'

test('halaman bagikan memuat tautan app', () => {
  const html = sharePage('lumos:abc', 'Judul', 'https://x.test/a.jpg')
  assert.match(html, /koyami:\/\/series\/lumos%3Aabc/)
  assert.match(html, /og:image/)
})

test('judul dan cover di-escape', () => {
  const html = sharePage('lumos:a', '<script>x</script>', 'javascript:alert(1)')
  assert.ok(!html.includes('<script>'))
  assert.ok(!html.includes('javascript:'))
})
