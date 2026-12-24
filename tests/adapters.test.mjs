import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { parseFeed, mergeTimeline } from '../src/data/adapters.ts'
import { postLink, checkSource } from '../src/data/links.ts'
import { platformOf } from '../src/data/model.ts'
const read = (name) => JSON.parse(readFileSync(new URL('../fixtures/' + name + '.json', import.meta.url)))
const ig = read('instagram')
const x = read('x')

test('Timeline pages retain earlier content and deduplicate by platform and stable post ID', () => {
  const row = (platform, key) => ({ platform, key, text: 'test' })
  const one = row('x', 'https://x.com/river/status/9007199254740993')
  const duplicate = row('x', 'https://x.com/renamed/status/9007199254740993')
  const two = row('x', 'https://x.com/river/status/9007199254740994')
  const photo = row('ig', 'https://www.instagram.com/p/9007199254740993/')
  const reel = row('ig', 'https://www.instagram.com/reel/9007199254740993/')
  const first = [one, photo]
  const merged = mergeTimeline(first, [duplicate, two, two, reel], 1)
  assert.deepEqual(merged, [one, photo, { ...two, page: 1 }])
  assert.equal(merged[0], one)
  assert.equal(mergeTimeline(merged, [two, duplicate], 2), merged)
  const newer = row('x', 'https://x.com/river/status/9007199254740995')
  assert.deepEqual(mergeTimeline(merged, [newer, duplicate]), [newer, ...merged])
})

test('Refresh fills or renews a video without changing its bookmark, page or neighbours', () => {
  const original = { platform: 'ig', key: 'https://www.instagram.com/p/clip/', media: 'poster', page: 2 }
  const other = { platform: 'ig', key: 'https://www.instagram.com/p/photo/' }
  const reel = { platform: 'ig', key: 'https://www.instagram.com/reel/clip/', video: 'first' }
  const filled = mergeTimeline([other, original], [reel])
  assert.deepEqual(filled, [other, { ...original, video: 'first' }])
  assert.equal(filled[0], other)
  assert.equal(mergeTimeline(filled, [reel]), filled)
  assert.equal(mergeTimeline(filled, [original]), filled)
  const renewed = { ...reel, video: 'second' }
  assert.equal(mergeTimeline(filled, [renewed], 3), filled)
  assert.deepEqual(mergeTimeline(filled, [renewed]), [other, { ...original, video: 'second' }])
  assert.equal(original.video, undefined)
})

test('Instagram maps nested captions and seconds, with stable sample ids', () => {
  const items = parseFeed('ig', ig, '', true)
  assert.equal(items.length, 2)
  const item = items[0]
  assert.equal(item.key, 'demo:ig:101')
  assert.equal(platformOf(item.key), 'ig')
  assert.equal(item.name, '山野来信')
  assert.equal(item.time, 1755302400000)
  assert.equal(item.sample.image, 'moraine')
  assert.match(item.text, /梦莲湖/)
})
test('X resolves authors by exact string id, retaining large ids', () => {
  const input = structuredClone(x)
  input.data[0].id = '1876543210987654321'
  const [item] = parseFeed('x', input)
  assert.equal(item.name, '陈屿')
  assert.equal(item.key, 'https://x.com/yu_frames/status/1876543210987654321')
  assert.equal(item.time, Date.parse(input.data[0].created_at))
  assert.equal(item.sample, undefined)
})
test('Configurable root path and array path are both supported', () => {
  const nested = { payload: [{ response: ig }] }
  const feed = parseFeed('ig', nested, 'payload.0.response')
  assert.deepEqual(parseFeed('ig', nested, 'payload.0.response.items'), feed)
  assert.equal(feed[0].key, 'https://www.instagram.com/p/DemoLake01/')
  assert.equal(feed[0].sample, undefined)
  assert.throws(() => parseFeed('ig', nested, 'toString'), /路径/)
})
test('Errors distinguish empty data, a wrong root, and malformed records', () => {
  assert.deepEqual(parseFeed('x', { data: [] }), [])
  assert.throws(() => parseFeed('ig', { data: [] }), /items/)
  assert.throws(
    () => parseFeed('ig', [null, {}, { text: 'hello', url: 'https://x.com/u/status/12' }]),
    /正文/,
  )
  assert.throws(() => parseFeed('x', [{ text: 'ignored', id: 9007199254740992 }]), /正文/)
})
test('Duplicate urls collapse, invalid rows skip, results bounded and images isolated', () => {
  const rows = [
    x.data[0],
    null,
    x.data[0],
    {},
    { id: 3, text: '<script>hi</script>', _sample: { image: 'attack' } },
  ]
  const posts = parseFeed('x', rows)
  assert.equal(posts.length, 2)
  assert.equal(posts[1].sample, undefined)
  assert.equal(posts[1].text, '<script>hi</script>')
  assert.equal(
    parseFeed(
      'x',
      Array.from({ length: 140 }, (_, i) => ({ text: 'a', id: i })),
    ).length,
    100,
  )
})
test('Sharing normalizes links and strips tracking', () => {
  assert.equal(
    postLink('分享 https://instagram.com/reel/aB_C-1/?igsh=abc。'),
    'https://www.instagram.com/reel/aB_C-1/',
  )
  assert.equal(
    postLink('看看 https://mobile.twitter.com/Chuan/status/987/photo/1?s=20'),
    'https://x.com/chuan/status/987',
  )
  assert.equal(postLink('https://x.com/i/web/status/123#x'), 'https://x.com/i/web/status/123')
})
test('Unsupported origins, credentials, or non-post links are rejected', () => {
  for (const link of [
    'http://x.com/u/status/4',
    'https://x.com.evil.org/u/status/4',
    'https://name@x.com/u/status/12',
    'https://instagram.com/accounts/login',
    'https://www.instagram.com/p/../p/link',
    'https://x.com:8443/u/status/4',
    'https://x.com/u/status/4/extra',
    'javascript:alert(1)',
  ])
    assert.equal(postLink(link), undefined, link)
})
test('Source addresses and paths have a narrow contract', () => {
  assert.deepEqual(checkSource('https://EXAMPLE.org/feed', 'result.0.posts'), {
    url: 'https://example.org/feed',
    path: 'result.0.posts',
  })
  for (const url of [
    'http://example.org',
    'https://me:pass@example.org',
    'https://example.org/#a',
    'https://example.org?secret=1',
    'file:///test',
    'not_a_url',
  ])
    assert.throws(() => checkSource(url, ''))
  assert.throws(() => checkSource('https://example.org', 'result..items'))
})
