import test from 'node:test'
import assert from 'node:assert/strict'
import { glassBudget, rowsInGlass, springSeconds } from '../src/components/liquid-glass/render-budget.ts'

test('Glass stays sharp at 60Hz, ignores isolated stalls, and recovers after motion', () => {
  const budget = glassBudget()
  for (const time of [42, 59, 76, 280, 296, 361, 378, 395, 431, 468]) {
    assert.equal(budget.sample(time), 2)
  }
  assert.equal(budget.sample(505), 1.25)
  assert.equal(budget.sample(522), 1.25)
  budget.reset()
  assert.equal(budget.sample(680), 2)
  for (let i = 1; i < 150; i++) assert.equal(budget.sample(680 + i * 16.67), 2)
})

test('Menu springs follow real elapsed time at low FPS without jumping on resume', () => {
  assert.equal(springSeconds(16), 0.016)
  assert.equal(springSeconds(50), 0.05)
  assert.ok(Math.abs(springSeconds(5000) - 1 / 15) < 0.00001)
  assert.equal(springSeconds(-1), 0)
})

test('Glass picks only intersecting variable-height rows with logarithmic offscreen work', () => {
  let y = -160000
  let reads = 0
  const rows = Array.from({ length: 4000 }, (_, i) => {
    const top = y
    y += i % 2 ? 420 : 134
    const bottom = y
    return {
      top,
      bottom,
      getBoundingClientRect() {
        reads++
        return { top, bottom }
      },
    }
  })
  for (const top of [-162000, -160000, -159999, -159866, 0, 600000, y - 5, y]) {
    const bottom = top + 420
    reads = 0
    const selected = rowsInGlass(rows, { top, bottom })
    assert.deepEqual(
      selected,
      rows.filter((r) => r.top < bottom && r.bottom > top),
    )
    assert.ok(reads <= Math.ceil(Math.log2(rows.length)) + selected.length + 1)
  }
  assert.deepEqual(rowsInGlass([], { top: 0, bottom: 20 }), [])
})
