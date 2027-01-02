import assert from 'node:assert/strict'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { runnerImport } from 'vite'
import { demoAccounts } from '../src/previewAccounts.ts'
import { ig } from '../src/platform.ts'
import { createReadingHistory, timelines } from '../src/xTimeline.ts'

const entry = fileURLToPath(new URL('../src/XFeed.tsx', import.meta.url))
const { module: { XFeed } } = await runnerImport(entry, { configFile: false, esbuild: { jsx: 'automatic' } })
const preview = fileURLToPath(new URL('../src/XPreview.tsx', import.meta.url))
const { module: { XPreview } } = await runnerImport(preview, { configFile: false, esbuild: { jsx: 'automatic' } })
const accounts = demoAccounts().x.saved
const render = (view, profile) => renderToStaticMarkup(createElement(XFeed, { view, profile, active: true }))
const show = page => renderToStaticMarkup(createElement(XPreview, { page, active: true, profile: accounts[0] }))

test('X starts with the site timeline strip and a translated quote, with no Chuan toolbar', () => {
  const home = show('for-you')
  assert.match(home, /aria-selected="true"[^>]*aria-haspopup="dialog"[^>]*>为你推荐/)
  assert.doesNotMatch(show('following'), /aria-haspopup="dialog"[^>]*>为你推荐/)
  assert.doesNotMatch(home, /最新帖子/)
  assert.match(home, /role="tablist".*?aria-selected="true"[^>]*>为你推荐.*?正在关注.*?管理时间线/s)
  assert.match(home, /显示原文.*?x-quote.*?图形实验室.*?WebGPU.*?volcano.webp/s)
  assert.match(show('following'), /aria-selected="true"[^>]*>正在关注/)
  assert.match(show('search'), /type="search"/)
  assert.match(show('history'), /<h1>历史<\/h1>/)
  assert.match(show('profile'), /<h1>个人资料<\/h1>/)
  for (const page of ['for-you', 'following', 'history', 'profile', 'search', 'space']) {
    assert.doesNotMatch(show(page), /section-back|返回当前平台首页|settings-open|x-section-title/)
  }
})

test('X moves one continuous track in tab order and only the selected page can receive focus', () => {
  for (const [index, page] of ['for-you', 'following', 'space', 'earth', 'city'].entries()) {
    const html = show(page)
    assert.ok(html.includes(`translateX(${-100 * index}%)`))
    const slots = [...html.matchAll(/class="x-feed-slot"([^>]*)>/g)]
    assert.equal(slots.length, index + 1)
    assert.deepEqual(slots.map(m => m[1].includes('inert')), slots.map((_, i) => i !== index))
  }
  for (const page of ['history', 'profile', 'search']) {
    assert.match(show(page), /class="x-timelines" hidden/)
  }
})

test('other platforms retain their section back control', async () => {
  const path = fileURLToPath(new URL('../src/ActionContent.tsx', import.meta.url))
  const { module: { ActionContent } } = await runnerImport(path, { configFile: false, esbuild: { jsx: 'automatic' } })
  const section = renderToStaticMarkup(createElement(ActionContent, { action: ig.actions[0], active: true }))
  assert.match(section, /aria-label="返回当前平台首页"/)
})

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

test('a topic pause only filters the recommended feed, preserving lists, search and following', () => {
  const pauses = { technology: Date.now() + 60000 }
  const filtered = (view, subset) => renderToStaticMarkup(
    createElement(XFeed, { view, profile: accounts[0], active: true, pauses, subset }))
  assert.doesNotMatch(filtered('for-you'), /data-post="(apollo|orbit|eruption)"/)
  assert.match(filtered('for-you'), /data-post="night"/)
  assert.match(filtered('for-you', ['apollo']), /data-post="apollo"/)
  assert.match(filtered('for-you', ['eruption']), /data-post="eruption"/)
  for (const view of ['following', 'profile', 'history']) {
    assert.equal(filtered(view), render(view, accounts[0]))
  }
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
      if (/data-post="(council|studio|denoise|finals|wallet|shortFilm)"/.test(attrs)) {
        assert.ok(author > 0 && author < text)
        assert.equal(media, -1)
        assert.doesNotMatch(content.slice(author), /<img\b/)
        continue
      }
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

test('all X feeds render the native-style grouped action order below the post content', () => {
  for (const view of ['for-you', 'following', 'profile']) {
    const page = render(view, accounts[0])
    for (const [, article] of page.matchAll(/<article\b[^>]*>([\s\S]*?)<\/article>/g)) {
      const more = article.indexOf('class="x-more"')
      const body = Math.max(article.lastIndexOf('</p>'), article.indexOf('class="post-media'))
      assert.ok(more > 0 && more < body)
      const footer = article.indexOf('class="x-post-actions"')
      assert.ok(footer > body)
      const actions = [...article.slice(footer).matchAll(/<button [^>]*aria-label="([^"]+)"/g)]
      assert.deepEqual(actions.map(m => m[1].split('，')[0]), ['回复', '转发', '喜欢', '浏览量', '收藏到书签', '分享'])
    }
  }
})
