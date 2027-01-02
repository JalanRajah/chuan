import assert from 'node:assert/strict'
import { test } from 'node:test'
import { readFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { runInNewContext } from 'node:vm'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { runnerImport } from 'vite'
import { emptyAccounts, liveMode } from '../src/live.ts'

const options = { configFile: false, esbuild: { jsx: 'automatic' } }
const load = async file => (await runnerImport(fileURLToPath(new URL('../src/' + file, import.meta.url)), options)).module
const { SiteControls } = await load('SiteControls.tsx')
const { AccountAvatar } = await load('AccountPicker.tsx')
const render = (component, props) => renderToStaticMarkup(createElement(component, props))
const assets = new URL('../../android/app/src/', import.meta.url)
const home = await readFile(new URL('debug/assets/x-home-tab.js', assets), 'utf8')
const install = await readFile(new URL('main/assets/reader.js', assets), 'utf8')
const controls = props => render(SiteControls, { reader: props })

test('live website has no local substitute posts, sample identities or duplicate title', () => {
  assert.equal(liveMode, false)
  for (const group of Object.values(emptyAccounts())) assert.deepEqual(group, { active: null, saved: [] })
  assert.equal(controls({}), '')
  assert.equal(controls({ page: { site: 'x', surface: 'web', host: 'x.com' } }), '')
  const avatar = render(AccountAvatar, { site: 'x', profile: { name: '芒果', label: '', handle: 'local-2' } })
  assert.match(avatar, /芒/)
  assert.doesNotMatch(avatar, /<img|local-2/)
})

test('only explicit sign-in and non-X detail pages need a shell header', () => {
  const header = controls({ header: true, page: { surface: 'login', host: 'x.com' } })
  assert.match(header, /x\.com/)
  assert.match(header, /完成/)
  assert.doesNotMatch(header, /input|form|password/i)
  assert.match(controls({ header: true, page: { site: 'ig', surface: 'detail' } }), /aria-label="返回"/)
  assert.match(controls({ page: { surface: 'error', error: '连接失败' } }), /连接失败.*?重试.*?返回/)
})

test('session history uses opaque string IDs and safe labels rather than copying a timeline', () => {
  assert.match(controls({ recent: [] }), /本次会话中打开过的 X 帖子/)
  const visited = controls({ recent: [{ id: '1934567890123456789', author: '<b>示例</b>' }] })
  assert.match(visited, /role="dialog"/)
  assert.match(visited, /&lt;b&gt;示例&lt;\/b&gt;/)
  assert.match(visited, /1934567890123456789/)
  assert.doesNotMatch(visited, /<article|<img|href=|<b>/)
})

function shortcut({ path = '/home', origin = 'https://x.com', frame, modal, nested, missing,
  current, disabled, hidden, labels = ['为你推荐', '正在关注', '关注者'], target = 'x-following' } = {}) {
  const clicks = []
  const visible = () => [1]
  const tabs = labels.map((textContent, i) => ({
    textContent, disabled, getClientRects: () => hidden === i ? [] : [1],
    getAttribute: key => key === 'aria-selected' ? String(current === i) : null,
    click: () => clicks.push(i),
  }))
  const bar = { getClientRects: visible, closest: () => nested,
    querySelectorAll: () => missing ? [] : tabs }
  const document = { querySelectorAll: selector => selector === '[role="tablist"]' ? [bar] : modal ? [bar] : [] }
  const window = {}
  const fn = runInNewContext('(' + home + ')', {
    document, location: { origin, pathname: path }, window, top: frame ? {} : window,
  })
  return [fn(target), clicks]
}

test('an explicit home shortcut only activates the exact visible X tab once', () => {
  assert.deepEqual(shortcut(), [true, [1]])
  assert.deepEqual(shortcut({ labels: ['For you', 'Following'], target: 'for-you' }), [true, [0]])
  assert.deepEqual(shortcut({ current: 1 }), [true, []])
  for (const options of [{ disabled: true }, { missing: true }, { nested: true }, { hidden: 1 },
    { labels: ['为你推荐', '正在关注的博主'] }]) assert.deepEqual(shortcut(options), [false, []])
  for (const options of [{ path: '/i/flow/login' }, { path: '/x/status/2' }, { frame: true },
    { modal: true }, { origin: 'https://x.com.example.org' }, { target: 'settings' }]) {
    assert.deepEqual(shortcut(options), [null, []])
  }
})

test('website mode only installs presentation rules and revokes them on login and media routes', () => {
  const location = { origin: 'https://x.com', pathname: '/home' }
  const events = {}
  const listen = (name, handler) => { events[name] = handler }
  const window = { addEventListener: listen, navigation: { addEventListener: listen } }
  class CSSStyleSheet { replaceSync(css) { this.text = css } }
  const document = { addEventListener: listen, adoptedStyleSheets: [] }
  const start = runInNewContext('(' + install + ')', { window, top: window, document, location, CSSStyleSheet })
  const routes = { FEED: '^/home$', DETAIL: '^/abc/status/123(/photo/1)?$', SAFE: '^/$' }
  const motion = []
  const watch = () => { motion.push('start'); return () => motion.push('stop') }
  start('x', [location.origin], routes, '^/i/flow/', 24, 12, 80, false, null, null,
    { base: '/*timeline*/', home: '/*home*/' }, watch)
  const visible = path => {
    location.pathname = path
    events.currententrychange()
    return document.adoptedStyleSheets.map(s => s.text).join('')
  }
  const homeStyle = visible('/home')
  assert.deepEqual(motion, ['start'])
  assert.match(homeStyle, /timeline.*home/)
  assert.doesNotMatch(homeStyle, /display: none|tweetTextarea|retweet/)
  assert.equal(events.click, undefined)
  assert.equal(events.keydown, undefined)
  assert.equal(events.navigate, undefined)
  for (const path of ['/i/lists/45', '/abc/status/123', '/abc', '/explore', '/search']) {
    assert.match(visible(path), /timeline/)
    assert.doesNotMatch(visible(path), /home/)
  }
  for (const path of ['/i/flow/login', '/', '/abc/status/123/photo/1', '/settings', '/account/access']) {
    assert.equal(visible(path), '')
  }
  assert.deepEqual(motion, ['start', 'stop'])
  assert.equal(visible('/home'), homeStyle)
  assert.deepEqual(motion, ['start', 'stop', 'start'])
  assert.equal(document.adoptedStyleSheets.length, 1)
})
