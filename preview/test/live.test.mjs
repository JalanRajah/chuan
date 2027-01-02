import assert from 'node:assert/strict'
import { test } from 'node:test'
import { readFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { runInNewContext } from 'node:vm'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { runnerImport } from 'vite'
import { emptyAccounts, liveMode, mergePosts } from '../src/live.ts'

const options = { configFile: false, esbuild: { jsx: 'automatic' } }
const load = async file => (await runnerImport(fileURLToPath(new URL('../src/' + file, import.meta.url)), options)).module
const { LiveFeed, SiteControls } = await load('LiveFeed.tsx')
const { AccountAvatar } = await load('AccountPicker.tsx')
const render = (component, props) => renderToStaticMarkup(createElement(component, props))
const source = await readFile(new URL('../../android/app/src/debug/assets/x-timeline.js', import.meta.url), 'utf8')
const bindPostBack = await readFile(new URL('../../android/app/src/debug/assets/x-post-back.js', import.meta.url), 'utf8')
const entry = {
  id: '1934567890123456789', handle: '@tester', name: 'Fixture', body: '<script>blocked()</script>',
  photos: [], counts: ['1', '2', '3', ''], avatar: '', video: false, age: '9m', liked: false, bookmarked: false,
}
const fixture = (reader = {}) => ({ reader: { rows: [], history: new Map(), query: '', ...reader }, view: 'for-you' })

test('a real feed never falls back to sample content or sample identities', () => {
  assert.equal(liveMode, false)
  for (const group of Object.values(emptyAccounts())) assert.deepEqual(group, { active: null, saved: [] })
  assert.doesNotMatch(render(LiveFeed, fixture()), /<article|在轨日记|@orbit_note/)
  const posts = render(LiveFeed, fixture({ rows: [entry] }))
  assert.match(posts, /class="entry"/)
  assert.match(posts, /class="x-post-actions"/)
  assert.match(posts, /打开 X 原帖/)
  assert.match(posts, /&lt;script&gt;/)
  assert.doesNotMatch(posts, /<script|在轨日记|视频动态|@orbit_note/)
  const avatar = render(AccountAvatar, { site: 'x', profile: { name: '芒果', label: '', handle: 'local-2' } })
  assert.match(avatar, /芒/)
  assert.doesNotMatch(avatar, /<img|local-2/)
})

test('read-only rows preserve order, never coerce big IDs and deduplicate scrolling pages', () => {
  const other = { ...entry, id: '1934567890123456790' }
  const first = [entry]
  assert.equal(mergePosts(first, [entry]), first)
  assert.deepEqual(mergePosts(first, [entry, other, other, { id: 'not-an-id' }]), [entry, other])
  const video = render(LiveFeed, fixture({ rows: [{ ...entry, body: '', video: true }] }))
  assert.match(video, /live-play/)
  assert.doesNotMatch(video, /视频动态|<p>/)
})

test('empty Following offers a way back to For You, sign-in shows the site without a local credential form', () => {
  const empty = render(LiveFeed, fixture({ noFollowing: true }))
  assert.match(empty, /暂无关注动态/)
  assert.match(empty, /返回为你推荐/)
  assert.doesNotMatch(empty, /重试|<article/)
  const header = render(SiteControls, { reader: { header: true, page: { surface: 'login', host: 'x.com' } } })
  assert.match(header, /x\.com/)
  assert.match(header, /完成/)
  assert.doesNotMatch(header, /input|form|password/i)
})

test('opening a post paints only that post, then leaves the site header on X', () => {
  const controls = (surface, site = 'x') => render(SiteControls, {
    reader: { header: true, page: { surface, site, host: site + '.com' } },
  })
  const pending = render(SiteControls, fixture({ header: true,
    page: { surface: 'opening', openingId: entry.id, site: 'x', host: 'x.com' },
    rows: [{ ...entry, id: '1', name: 'Other author' }, entry], history: new Map(),
  }))
  assert.match(pending, /aria-busy="true"/)
  assert.match(pending, /Fixture/)
  assert.equal((pending.match(/aria-label="返回"/g) ?? []).length, 1)
  assert.doesNotMatch(pending, /Other author|x\.com|打开 X 原帖|原帖数据/)
  assert.equal(controls('post'), '')
  assert.match(controls('login'), /完成/)
  assert.match(controls('official'), /aria-label="返回"/)
  assert.match(controls('detail', 'instagram'), /aria-label="返回"/)
})

test('X Back follows the reader history only on the original post and outside media or dialogs', () => {
  const path = '/tester/status/123'
  let listener, backs = 0
  const ctx = environment(null, path)
  ctx.window.navigation = { currentEntry: { key: 'root' } }
  ctx.window.addEventListener = (name, callback) => { if (name === 'click') listener = callback }
  ctx.history = { length: 2, back: () => backs++ }
  const install = runInNewContext('(' + bindPostBack + ')', ctx)
  install('https://x.com/tester/status/124')
  assert.equal(listener, undefined)
  install('https://x.com' + path)
  function click(label, { nested = false, top = 8, trusted = true } = {}) {
    const button = {
      closest: () => nested, getBoundingClientRect: () => ({ top, left: 10 }),
      getAttribute: key => key === 'aria-label' ? label : null,
    }
    let prevented = false, stopped = false
    listener({ isTrusted: trusted, target: { closest: () => button },
      preventDefault: () => { prevented = true }, stopImmediatePropagation: () => { stopped = true } })
    assert.equal(prevented, stopped)
    return prevented
  }
  assert.equal(click('Back'), true)
  assert.equal(click('返回'), true)
  assert.equal(click('Back', { nested: true }), false)
  assert.equal(click('Back', { top: 600 }), false)
  assert.equal(click('Back', { trusted: false }), false)
  assert.equal(click('Follow'), false)
  for (const to of [path + '/photo/1', '/tester/status/124', '/i/flow/login']) {
    ctx.location.pathname = to
    assert.equal(click('Back'), false)
  }
  ctx.location.pathname = path
  ctx.window.navigation.currentEntry.key = 'different'
  assert.equal(click('Back'), false)
  assert.equal(backs, 2)
})

function environment(document, path = '/home') {
  const window = {}
  return { window, top: window, document, location: { origin: 'https://x.com', pathname: path }, URL, URLSearchParams }
}
const script = ctx => runInNewContext('(' + source + ')', ctx)
test('timeline probe rejects foreign origins, login pages, challenges, subframes and visible prompts', () => {
  const never = new Proxy({}, { get() { throw Error('document should stay untouched') } })
  for (const path of ['/i/flow/login', '/account/access', '/settings', '/messages', '/some/status/123']) {
    assert.equal(script(environment(never, path))('', false), null)
  }
  const other = environment(never)
  other.location.origin = 'https://x.com.other.example'
  assert.equal(script(other)('', false), null)
  assert.equal(script({ ...environment(never), top: {} })('', false), null)
  const doc = { querySelectorAll: () => [{ getClientRects: () => [1] }] }
  assert.equal(script(environment(doc))('', false).status, 'prompt')
})

test('mobile X uses semantic articles, visible tab labels, and only first-party permalinks and images', () => {
  const link = { origin: 'https://x.com', pathname: '/tester/status/' + entry.id, innerText: '9m' }
  const article = {
    getClientRects: () => [1],
    querySelector(s) {
      if (s === 'a[href*="/status/"]') return link
      if (s === 'div[lang]') return { cloneNode: () => ({ textContent: 'Hello', querySelectorAll: () => [] }) }
      return null
    },
    querySelectorAll(s) {
      if (s.includes('tweetPhoto')) return [{ src: 'https://pbs.twimg.com/media/photo?name=small&tracking=1' },
        { src: 'https://other.example/track' }, { src: 'https://pbs.twimg.com.evil.example/media/x' }]
      return []
    },
  }
  let active = 'For you', clicks = 0
  const tabs = ['For you', 'Following'].map(label => ({
    innerText: label, textContent: label.repeat(2), closest: () => null, querySelectorAll: () => [],
    getAttribute: key => key === 'aria-selected' ? String(active === label) : null,
    click() { clicks++ },
  }))
  const main = { querySelectorAll: s => s.startsWith('article') ? [article, article] : [] }
  const doc = {
    querySelector: s => s.startsWith('main') ? main : null,
    querySelectorAll: s => s.includes('tablist') ? tabs : [],
  }
  const read = script(environment(doc))
  const result = read('', false)
  assert.equal(result.status, 'ready')
  assert.equal(result.selected, 'for-you')
  assert.equal(result.posts.length, 1)
  assert.equal(result.posts[0].body, 'Hello')
  assert.deepEqual([...result.posts[0].photos], ['https://pbs.twimg.com/media/photo?name=small'])
  link.origin = 'https://other.example'
  assert.equal(read('', false).posts.length, 0)
  assert.equal(read('x-following', false).status, 'switching')
  assert.equal(read('x-following', false, true).status, 'waiting')
  assert.equal(clicks, 1)
  active = 'Following'
  main.querySelectorAll = s => s.startsWith('h1') ? [{ getClientRects: () => [1], innerText: 'Welcome to X!' }] : []
  assert.equal(read('x-following', false, true).status, 'no-following')
})
