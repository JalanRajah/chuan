import assert from 'node:assert/strict'
import { test } from 'node:test'
import { carryPose, dropSlot, placeShortcut, readDockOrder, saveDockOrder } from '../src/dockEditor.ts'

const defaults = ['ig', 'x', 'xhs', 'dy']
const samples = ['sample-Bluesky']
const phone = { left: 88, top: 142, width: 214, height: 48 }

test('pickup starts at the touched tile and gradually releases an off-centre grip', () => {
  const tile = { left: 124, top: 253, width: 47, height: 55 }
  const grip = { x: 132, y: 291 }
  const at = distance => carryPose(tile, grip, { x: 132, y: 291 - distance }, distance)
  assert.deepEqual(at(0), { x: 124, y: 253, width: 47, height: 55 })
  assert.deepEqual(at(4), at(0))
  assert.ok(Math.abs(at(4.1).y - at(4).y) < .12)
  const mid = at(28)
  assert.ok(mid.x > 108 && mid.x < 124)
  assert.ok(mid.height > 48 && mid.height < 55)
  assert.deepEqual(at(52), { x: 108, y: 197, width: 48, height: 48 })
  assert.deepEqual(carryPose(tile, grip, grip, 80), { x: 108, y: 249, width: 48, height: 48 })
})

test('move and insert share the same destination slot and cannot duplicate an icon', () => {
  const original = [...defaults]
  assert.deepEqual(placeShortcut(original, 'x', 3), ['ig', 'xhs', 'dy', 'x'])
  assert.deepEqual(placeShortcut(original, 'xhs', 0), ['xhs', 'ig', 'x', 'dy'])
  assert.deepEqual(placeShortcut(original, 'ig', -1), defaults)
  assert.deepEqual(placeShortcut(original, 'sample-Bluesky', 2), ['ig', 'x', 'sample-Bluesky', 'xhs', 'dy'])
  assert.deepEqual(placeShortcut([], 'x', 3), ['x'])
  assert.deepEqual(original, defaults)
})

test('the gap uses the expanded width, with a small forgiving edge and a clear outside', () => {
  const at = (x, y, count) => dropSlot({ x, y }, phone, 390, 0, count)
  for (let i = 0; i < 4; i++) assert.equal(at(117 + i * 52, 166, 4), i)
  assert.equal(at(195, 166, 5), 2)
  assert.equal(at(310, 165, 5), 4)
  assert.equal(at(195, 200, 4), 2)
  assert.equal(at(195, 226, 4), null)
  assert.equal(at(22, 166, 4), null)
  assert.equal(at(350, 166, 4), null)
  assert.equal(at(194, 165, 1), 0)
  const wide = { ...phone, width: 366, left: 12 }
  assert.equal(dropSlot({ x: 194, y: 168 }, wide, 390, 104, 12), 5)
  assert.equal(dropSlot({ x: 367, y: 168 }, wide, 390, 264, 12), 11)
})

test('order is independent of appearance and startup, and explicit empty survives restart', t => {
  const prior = Object.getOwnPropertyDescriptor(globalThis, 'localStorage')
  t.after(() => {
    if (prior) Object.defineProperty(globalThis, 'localStorage', prior)
    else delete globalThis.localStorage
  })
  const store = new Map([['chuan.startPage','x']])
  Object.defineProperty(globalThis, 'localStorage', {
    configurable: true, value: { getItem: k => store.get(k), setItem: (k,v) => store.set(k,v) },
  })
  const read = () => readDockOrder(defaults, samples)
  assert.deepEqual(read(), defaults)
  assert.equal(saveDockOrder([]), true)
  assert.deepEqual(read(), [])
  assert.equal(saveDockOrder(['x', 'x', 'unknown', ...samples]), true)
  assert.deepEqual(read(), ['x', ...samples])
  for (const broken of ['{}', 'not json', '["unknown"]', '["ig", 4]']) {
    store.set('chuan.dockPlatforms.v1', broken)
    assert.deepEqual(read(), defaults)
  }
  assert.equal(store.get('chuan.startPage'), 'x')
  assert.equal(store.size, 2)
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, get() { throw Error('blocked') } })
  assert.deepEqual(read(), defaults)
  assert.equal(saveDockOrder([]), false)
})
