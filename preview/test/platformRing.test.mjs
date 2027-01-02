import assert from 'node:assert/strict'
import { test } from 'node:test'
import { focusAngle, measureRing, snapAngle } from '../src/platformRing.ts'

test('the four app icons occupy distinct positions, with a larger front icon and a visible rear icon', () => {
  const { size, step, project } = measureRing(4, 374, 146)
  const [front, right, rear, left] = [0, 1, 2, 3].map(i => project(step * i))
  assert.equal(front.x, 0)
  assert.ok(front.y > rear.y && front.scale > right.scale && right.scale > rear.scale)
  assert.ok(right.x > size / 2 && left.x < -size / 2)
  assert.ok(Math.abs(right.yaw) < 60 && Math.abs(left.yaw) < 60)
  assert.ok(rear.y + .16 * rear.scale * size < front.y - .5 * front.scale * size)
})

test('all rotation angles fit the sheet in narrow, normal and landscape windows', () => {
  for (const [width, height] of [[289, 113], [374, 146], [544, 94], [544, 212]]) {
    for (const count of [1, 2, 4, 5, 7, 8, 12, 24]) {
      const { size, project } = measureRing(count, width, height)
      for (let angle = 0; angle < 360; angle++) {
        const { x, y, scale, yaw, opacity } = project(angle)
        if (opacity === 0) continue
        const half = scale * size / 2
        assert.ok(Math.abs(x) + half * Math.cos(yaw * Math.PI / 180) < width / 2)
        assert.ok(Math.abs(y) + half < height / 2)
      }
    }
  }
})

test('focus follows the short path in both directions and a flick never causes an extra revolution', () => {
  const { step, perPixel } = measureRing(4, 374, 146)
  assert.equal(focusAngle(0, 3, step), 90)
  assert.equal(focusAngle(-270, 0, step), -360)
  assert.equal(focusAngle(270, 2, step), 180)
  assert.equal(snapAngle(-66 * perPixel, -220, step), -90)
  assert.equal(snapAngle(-90, -4000, step), -90)
  assert.equal(snapAngle(70, 4000, step), 90)
  assert.equal(snapAngle(-90 + 8, 0, step), -90)
})

test('front icons are half their former size, independent of the extra examples', () => {
  for (const count of [4, 12, 24]) {
    const { size, project, step, perPixel } = measureRing(count, 374, 146)
    const front = size * project(0).scale
    assert.ok(front > 50 && front < 52)
    assert.equal(snapAngle(-70 * perPixel, -150, step), -step)
  }
})

test('a moving window keeps only five prominent icons and two faded neighbours at rest', () => {
  for (const count of [8, 12, 24]) {
    const { step, project } = measureRing(count, 374, 146)
    for (let front = 0; front < count; front++) {
      const icons = Array.from({ length: count }, (_, i) => project((i - front) * step))
      assert.equal(icons.filter(icon => icon.opacity > .9).length, 5)
      assert.equal(icons.filter(icon => icon.opacity > 0).length, 7)
      assert.equal(icons[front].depth, 1)
      assert.ok(icons[(front + count - 1) % count].x < 0)
      assert.ok(icons[(front + 1) % count].x > 0)
    }
  }
})

test('a drag can scroll past the edge without exposing the back of the ring', () => {
  const { project, step } = measureRing(12, 374, 146)
  for (let offset = 0; offset < 360; offset++) {
    const cards = Array.from({ length: 12 }, (_, i) => project(i * step + offset))
    const visible = cards.filter(c => c.opacity > 0)
    assert.ok(visible.length >= 6 && visible.length <= 7)
    assert.ok(visible.every(c => c.depth > 0 && c.opacity <= 1))
  }
  assert.equal(project(3.5 * step).opacity, 0)
  assert.equal(project(-3.5 * step).opacity, 0)
  assert.equal(project(180).opacity, 0)
  assert.equal(focusAngle(0, 11, step), step)
})
