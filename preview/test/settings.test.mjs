import assert from 'node:assert/strict'
import { test } from 'node:test'
import { readStartPage, saveStartPage } from '../src/settings.ts'

test('start page follows enabled platforms, persists by stable ID and keeps the old appearance untouched', t => {
  const oldAppearance = JSON.stringify({ sidebarOpacity: 52, movableDock: true })
  const stored = new Map([['chuan.appearance', oldAppearance]])
  const original = Object.getOwnPropertyDescriptor(globalThis, 'localStorage')
  t.after(() => {
    if (original) Object.defineProperty(globalThis, 'localStorage', original)
    else delete globalThis.localStorage
  })
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: {
    getItem: key => stored.get(key) ?? null,
    setItem: (key, value) => stored.set(key, value),
  } })
  const all = [{ value: 'ig' }, { value: 'x' }, { value: 'xhs' }, { value: 'dy' }]
  assert.equal(readStartPage(all), 'ig')
  assert.equal(readStartPage(all.slice(2)), 'xhs')
  for (const { value } of all) {
    assert.equal(saveStartPage(value), true)
    assert.equal(readStartPage([...all].reverse()), value)
    assert.equal(stored.get('chuan.appearance'), oldAppearance)
  }
  assert.equal(readStartPage(all.slice(1, 3)), 'x')
  assert.equal(readStartPage(all), 'dy')
  for (const bad of ['', 'retired', 'https://example.org/profiles', '{}', 'constructor']) {
    stored.set('chuan.startPage', bad)
    assert.equal(readStartPage(all), 'ig')
  }
  assert.equal(stored.size, 2)
  Object.defineProperty(globalThis, 'localStorage', { get() { throw new Error('Storage unavailable') } })
  assert.equal(readStartPage(all), 'ig')
  assert.equal(saveStartPage('x'), false)
})
