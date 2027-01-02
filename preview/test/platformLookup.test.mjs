import assert from 'node:assert/strict'
import { test } from 'node:test'
import { platformEntry } from '../src/platformLookup.ts'

test('the platform search catalog follows dock changes without altering order', () => {
  const order = Object.freeze(['dy', 'ig'])
  assert.equal(platformEntry('ig', 'Instagram', order).scope, 'pinned')
  assert.equal(platformEntry('x', 'X', order).scope, 'available')
  assert.equal(platformEntry('x', 'X', [...order, 'x']).scope, 'pinned')
  assert.deepEqual(order, ['dy', 'ig'])
})

test('a sample stays a sample after being dragged to the demo dock', () => {
  const entry = platformEntry('sample-YouTube', 'YouTube（示例）', ['sample-YouTube'])
  assert.equal(entry.scope, 'samples')
  assert.equal(entry.label, 'YouTube')
  assert.ok(entry.keywords.includes('油管'))
})

test('aliases belong to their own platforms and new platforms need no hardcoded alias', () => {
  for (const [id, alias] of [['x','推特'], ['x','twitter'], ['ig','ins'], ['xhs','rednote'], ['dy','douyin']]) {
    assert.ok(platformEntry(id, '平台', []).keywords.includes(alias))
  }
  assert.deepEqual(platformEntry('new', '新平台', []), {
    label: '新平台', value: 'new', scope: 'available', keywords: [],
  })
})
