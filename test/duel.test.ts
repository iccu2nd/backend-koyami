import assert from 'node:assert/strict'
import { test } from 'node:test'
import { allowed, newFighter, outcome, resolve } from '../src/core/duel.js'

test('duel: tangkis menahan serang, ulti menembus', () => {
  const a = { ...newFighter(), energy: 3 }
  assert.equal(resolve(a, 'attack', newFighter(), 'block')[1].hp, 5)
  assert.equal(resolve(a, 'ulti', newFighter(), 'block')[1].hp, 3)
  assert.equal(allowed(newFighter(), 'attack'), false)
  assert.deepEqual(resolve(a, 'ulti', a, 'counter').map(f => f.hp), [3, 5])
  assert.equal(resolve({ ...a, hp: 2 }, 'attack', newFighter(), 'charge')[1].hp, 3)
  assert.equal(outcome(newFighter(), newFighter(), 20), -1)
})
