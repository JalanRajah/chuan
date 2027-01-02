import assert from 'node:assert/strict'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { runnerImport } from 'vite'
import { demoAccounts } from '../src/previewAccounts.ts'
import { createReadingHistory, timelines } from '../src/xTimeline.ts'

const entry = fileURLToPath(new URL('../src/XFeed.tsx', import.meta.url))
const { module: { XFeed } } = await runnerImport(entry, { configFile: false, esbuild: { jsx: 'automatic' } })
const accounts = demoAccounts().x.saved
const render = (view, profile) => renderToStaticMarkup(createElement(XFeed, { view, profile, active: true }))

test('X starts on For You and renders a different, ordered Following timeline', () => {
  const postIds = html => Array.from(html.matchAll(/data-post="([^"]+)"/g), match => match[1])
  const home = render(undefined, accounts[0])
  const following = render('following', accounts[0])
  assert.deepEqual(postIds(home), timelines['for-you'])
  assert.deepEqual(postIds(following), timelines.following)
  assert.notDeepEqual(postIds(home), postIds(following))
  assert.match(home, /从空间站回看地球/)
  assert.match(following, /绕去海边走了一圈/)
})

test('X places every attachment below the post text, including the first post and photo pairs', () => {
  for (const view of ['for-you', 'following', 'profile']) {
    const page = render(view, accounts[0])
    const articles = [...page.matchAll(/<article\b([^>]*)>([\s\S]*?)<\/article>/g)]
    assert.equal(articles.length, view === 'profile' ? 1 : timelines[view].length)
    for (const [, attrs, content] of articles) {
      assert.match(content, /^<div class="entry"><div class="portrait/)
      const author = content.indexOf('class="attribution"')
      const text = content.lastIndexOf('</p>')
      const media = content.indexOf('class="post-media')
      assert.ok(author > 0 && author < text && text < media)
      const pictures = content.slice(media).match(/<img\b/g) ?? []
      assert.equal(pictures.length, attrs.includes('data-post="apollo"') ? 2 : 1)
    }
  }
  const home = render('for-you', accounts[0])
  assert.match(home, /城市的灯光把海岸线描得这么清楚。<\/p><div class="post-media"><img [^>]*iss040e090540\.jpg/)
  assert.equal((home.match(/<img [^>]*iss040e090540\.jpg/g) ?? []).length, 1)
})

test('X viewing history is local to one account and session, newest first without duplicates', () => {
  const history = createReadingHistory()
  const [a, b] = accounts.map(account => account.handle)
  history.record(a, 'apollo', 1)
  history.record(a, 'ridge', 2)
  history.record(b, 'orbit', 3)
  history.record(a, 'apollo', 4)
  assert.deepEqual(history.read(a), [{ id: 'apollo', time: 4 }, { id: 'ridge', time: 2 }])
  assert.deepEqual(history.read(b), [{ id: 'orbit', time: 3 }])
  assert.deepEqual(createReadingHistory().read(a), [])
  assert.match(render('history', accounts[0]), /还没有浏览记录/)
})

test('the X profile uses only the selected account and handles a signed-out preview', () => {
  for (const account of accounts) {
    const profile = render('profile', account)
    assert.ok(profile.includes('<h1>' + account.name + '</h1>'))
    assert.match(profile, /正在关注/)
    assert.match(profile, /关注者/)
    for (const other of accounts) assert.equal(profile.includes(other.handle), other === account)
  }
  assert.match(render('profile'), /尚未选择 X 账号/)
})

test('all X feeds render the native-style grouped action order below the media', () => {
  for (const view of ['for-you', 'following', 'profile']) {
    const page = render(view, accounts[0])
    for (const [, article] of page.matchAll(/<article\b[^>]*>([\s\S]*?)<\/article>/g)) {
      assert.ok(article.indexOf('class="x-more"') < article.indexOf('class="post-media'))
      const footer = article.indexOf('class="x-post-actions"')
      assert.ok(footer > article.indexOf('class="post-media'))
      const actions = [...article.slice(footer).matchAll(/<button [^>]*aria-label="([^"]+)"/g)]
      assert.deepEqual(actions.map(m => m[1].split('，')[0]), ['回复', '转发', '喜欢', '浏览量', '收藏到书签', '分享'])
    }
  }
})
