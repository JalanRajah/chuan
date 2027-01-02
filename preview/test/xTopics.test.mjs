import assert from 'node:assert/strict'
import { test } from 'node:test'
import { timelines } from '../src/xTimeline.ts'
import { activePauses, pauseDuration, toggleTopic, topicIds, topicNames, visibleRecommendations } from '../src/xTopics.ts'

const start = 1_800_000_000_000
const hour = 60 * 60 * 1000
const feed = timelines['for-you']

test('the iOS topic picker has nine switches in order, each with matching preview posts', () => {
  assert.deepEqual(Object.values(topicNames), [
    '政治', '体育', '商业和金融', '科技', '娱乐与艺术', '人工智能', '游戏竞技', '加密货币', '视频',
  ])
  let pauses = {}
  for (const id of topicIds) {
    const before = visibleRecommendations(feed, pauses, start)
    pauses = toggleTopic(pauses, id, start)
    const after = visibleRecommendations(feed, pauses, start)
    assert.ok(after.length < before.length, id)
    assert.deepEqual(after, before.filter(post => after.includes(post)))
  }
  assert.deepEqual(visibleRecommendations(feed, pauses, start), [])
  assert.deepEqual(visibleRecommendations(feed, {}, start), feed)
})

test('each paused topic lasts exactly 24 hours and can be restored early', () => {
  assert.equal(pauseDuration, 24 * hour)
  const first = toggleTopic({}, 'technology', start)
  const second = toggleTopic(first, 'sports', start + hour)
  assert.deepEqual(first, { technology: start + 24 * hour })
  assert.deepEqual(second, { ...first, sports: start + 25 * hour })
  assert.deepEqual(toggleTopic(second, 'sports', start + 2 * hour), first)
  const posts = ['eruption', 'wave', 'studio']
  assert.deepEqual(visibleRecommendations(posts, second, start + 24 * hour - 1), ['studio'])
  assert.deepEqual(visibleRecommendations(posts, second, start + 24 * hour), ['eruption', 'studio'])
  assert.deepEqual(activePauses(second, start + 24 * hour), { sports: start + 25 * hour })
  assert.deepEqual(visibleRecommendations(posts, second, start + 25 * hour), posts)
  assert.deepEqual(activePauses(second, start + 25 * hour), {})
})

test('reading saved pauses ignores expired, unrecognised and malformed entries', () => {
  for (const value of [null, 'video', [], 2, undefined, false]) assert.deepEqual(activePauses(value, start), {})
  assert.deepEqual(activePauses({
    politics: start, sports: start - 1, business: start + 25 * hour, technology: 'later',
    entertainment: Infinity, ai: false, gaming: NaN, nonexistent: start + 1, video: start + 1,
  }, start), { video: start + 1 })
})
