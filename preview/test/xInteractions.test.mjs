import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  byline, createXActivity, followedPosts, followingDelta, formatCount, postCounts,
  postLink, reactionFor, recommendations, textLimit,
} from '../src/xInteractions.ts'
import { timelines } from '../src/xTimeline.ts'

test('likes, reposts and bookmarks are reversible, shared by post and isolated by account', () => {
  const store = createXActivity()
  const base = store.read('nora')
  const id = 'orbit'
  const start = postCounts(id, reactionFor(base, id))
  let renders = 0
  const stop = store.subscribe(() => renders++)
  for (const kind of ['liked', 'reposted', 'bookmarked']) store.update('nora', { kind, id })
  const current = reactionFor(store.read('nora'), id)
  assert.equal(current.bookmarked, true)
  assert.equal(current.liked, true)
  assert.equal(current.reposted, true)
  assert.deepEqual(postCounts(id, current), { ...start, likes: start.likes + 1, reposts: start.reposts + 1 })
  assert.equal(store.read('adam'), base)
  assert.equal(reactionFor(store.read('nora'), 'apollo').bookmarked, false)
  assert.equal(reactionFor(base, id).liked, false)
  assert.equal(renders, 3)
  stop()
  for (const kind of ['reposted', 'bookmarked', 'liked']) store.update('nora', { kind, id })
  assert.deepEqual(reactionFor(store.read('nora'), id), reactionFor(base, id))
  assert.equal(renders, 3)
})

test('reply and quote drafts count only on valid submission, independently of ordinary reposts', () => {
  const store = createXActivity()
  const id = 'profile'
  const current = () => reactionFor(store.read('me'), id)
  const before = postCounts(id, current())
  store.update('me', { kind: 'reply', id, text: '   ' })
  store.update('me', { kind: 'quote', id, text: '🚀'.repeat(textLimit + 1) })
  assert.deepEqual(postCounts(id, current()), before)
  store.update('me', { kind: 'reply', id, text: '  喜欢这张  ' })
  store.update('me', { kind: 'quote', id, text: '🚀'.repeat(textLimit) })
  store.update('me', { kind: 'reposted', id })
  assert.deepEqual(current().replies, ['喜欢这张'])
  assert.equal(current().quotes.length, 1)
  assert.deepEqual(postCounts(id, current()), { ...before, replies: before.replies + 1, reposts: before.reposts + 2 })
  store.update('me', { kind: 'reposted', id })
  assert.equal(postCounts(id, current()).reposts, before.reposts + 1)
  assert.equal(reactionFor(createXActivity().read('me'), id).quotes.length, 0)
})

test('following or unfollowing changes all posts by that author and the profile count', () => {
  const store = createXActivity()
  const read = () => store.read('a')
  assert.deepEqual(followedPosts(read()), timelines.following)
  store.update('a', { kind: 'follow', author: byline.orbit })
  assert.equal(followingDelta(read()), 1)
  assert.ok(followedPosts(read()).includes('orbit'))
  assert.ok(followedPosts(read()).includes('wave'))
  store.update('a', { kind: 'follow', author: byline.apollo })
  assert.equal(followingDelta(read()), 0)
  assert.ok(!followedPosts(read()).some(id => byline[id] === byline.apollo))
  assert.deepEqual(followedPosts(store.read('b')), timelines.following)
  const listed = followedPosts(read())
  assert.equal(new Set(listed).size, listed.length)
  for (const author of [...read().following]) store.update('a', { kind: 'follow', author })
  assert.deepEqual(followedPosts(read()), [])
})

test('shared links select the sample post without sharing account options or duplicating posts', () => {
  for (const id of [...timelines.following, ...timelines['for-you']]) {
    const url = new URL(postLink('https://example.org/test/?accounts=many&v=1#ig', id))
    assert.equal(url.href, 'https://example.org/test/?post=' + id + '#x')
    const feed = recommendations(url.search)
    assert.equal(feed[0], id)
    assert.equal(feed.filter(item => item === id).length, 1)
  }
  for (const value of ['unknown','__proto__','profile','constructor','']) {
    assert.deepEqual(recommendations('?post=' + value), timelines['for-you'])
  }
})

test('localized metrics keep exact small counts and compact large view totals', () => {
  assert.equal(formatCount(637), '637')
  assert.equal(formatCount(8326), '8,326')
  assert.equal(formatCount(15832), '1.6万')
  assert.equal(formatCount(20000), '2万')
})
