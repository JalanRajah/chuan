import assert from 'node:assert/strict'
import { join } from 'node:path'
import { chromium } from 'playwright'
import { build } from 'vite'
import { platform, menuAction } from './navigation.mjs'

const outDir = 'test-results/browser-ui'
await build({ mode: 'browser-apk', logLevel: 'error', build: { outDir } })
const browser = await chromium.launch({
  executablePath: process.env.CHROMIUM_PATH,
  args: ['--disable-webgl'],
})
const origin = 'https://appassets.androidplatform.net'
const failed = []
try {
  const app = await browser.newPage({
    viewport: { width: 390, height: 844 },
    isMobile: true,
    hasTouch: true,
    locale: 'zh-CN',
    reducedMotion: 'reduce',
  })
  app.setDefaultTimeout(5000)
  app.on('pageerror', (error) => failed.push(error.message))
  await app.route('**/*', async (route) => {
    const url = new URL(route.request().url())
    if (url.origin !== origin || !url.pathname.startsWith('/assets/www/')) {
      failed.push(url.href)
      return route.abort()
    }
    return route.fulfill({ path: join(outDir, url.pathname.slice('/assets/www/'.length)) })
  })
  // Simulate the native boundary only. These tests never contact either website.
  await app.addInitScript(() => {
    window.calls = []
    window.ChuanNative = {
      postMessage(text) {
        const req = JSON.parse(text)
        window.calls.push(req)
        let value = true
        let error
        switch (req.op) {
          case 'init':
            value = { saved: [], sources: {}, demo: false, textOnly: false }
            break
          case 'put':
            value = req.record
            break
          case 'remove':
            break
          case 'takeShare':
            value = window.shared || ''
            window.shared = ''
            break
          case 'notices':
            value = 'LICENSE'
            break
          case 'browser':
            if (req.action === 'show') {
              if (window.noProfiles) {
                error = '请更新 Android System WebView，以支持独立浏览会话'
                break
              }
              const ig = req.platform === 'ig'
              window.dispatchEvent(
                new CustomEvent('chuan-page', {
                  detail: {
                    platform: req.platform,
                    host: ig ? 'www.instagram.com' : 'x.com',
                    canBack: true,
                    canForward: true,
                    progress: 100,
                    error: '',
                    post: ig ? 'https://www.instagram.com/p/abc/' : '',
                  },
                }),
              )
            }
            break
          default:
            throw new Error('Unexpected bridge call ' + req.op)
        }
        queueMicrotask(() => this.onmessage({ data: JSON.stringify({ id: req.id, value, error }) }))
      },
    }
  })
  const last = () => app.evaluate(() => window.calls.filter((req) => req.op === 'browser').at(-1))
  const button = (name) => app.getByRole('button', { name, exact: true })
  const back = () => app.evaluate(() => window.chuanBack())
  const entry = origin + '/assets/www/index.html'
  await app.goto(entry)
  await app.waitForFunction(() => window.calls.some((request) => request.action === 'show'))
  const selected = () => app.getByRole('tab', { selected: true }).innerText()
  assert.deepEqual(await app.getByRole('tab').allInnerTexts(), ['Instagram', 'X'])
  assert.equal(await selected(), 'Instagram')
  assert.equal(await app.getByText(/^(全部|首页|快速访问)$/).count(), 0)
  assert.equal(await back(), false)
  const show = await last()
  assert.equal(show.action, 'show')
  assert.equal(show.platform, 'ig')
  assert.equal(show.overlay, false)
  assert.equal(show.top, 0)
  assert.ok(show.bottom <= (844 - 80) / 844)
  assert.ok(
    await app.evaluate(() => window.calls.every((req) => req.action !== 'show' || req.platform === 'ig')),
  )
  await app.screenshot({ path: 'test-results/browser-initial.png' })
  for (const [label, action] of [
    ['后退', 'back'],
    ['前进', 'forward'],
    ['刷新网页', 'reload'],
  ]) {
    await menuAction(app, label)
    assert.ok(await app.evaluate((action) => window.calls.some((req) => req.action === action), action))
  }
  await button('功能菜单').click()
  await app.getByRole('menuitem', { name: '本机收藏' }).waitFor()
  assert.equal((await last()).overlay, true)
  await app.screenshot({ path: 'test-results/browser-menu.png' })
  assert.equal(await back(), true)
  await app.getByRole('menuitem').first().waitFor({ state: 'hidden' })
  assert.equal((await last()).overlay, false)
  await menuAction(app, '收藏当前帖子')
  await app.getByRole('dialog').waitFor()
  assert.equal((await last()).overlay, true)
  await app.getByPlaceholder('给这条收藏起个名字').fill('第一条收藏')
  await button('保存到收藏').click()
  await app.getByRole('dialog').waitFor({ state: 'hidden' })
  assert.equal((await last()).overlay, false)
  await app.evaluate(() =>
    window.dispatchEvent(
      new CustomEvent('chuan-page', {
        detail: {
          platform: 'ig',
          host: 'www.instagram.com',
          canBack: false,
          canForward: false,
          progress: 100,
          error: '网页载入失败',
          post: '',
        },
      }),
    ),
  )
  await app.getByRole('button', { name: /网页载入失败/ }).waitFor()
  const retry = await app.locator('.site-retry').boundingBox()
  const bounds = await app.locator('.bottom-tabs').boundingBox()
  assert.ok(retry.x + retry.width <= bounds.x)
  await platform(app, 'X')
  await app.waitForFunction(() => window.calls.at(-1).platform === 'x')
  assert.equal(await selected(), 'X')
  await button('功能菜单').click()
  assert.ok(await app.getByRole('menuitem', { name: '收藏当前帖子' }).isDisabled())
  assert.equal(await back(), true)
  await app.getByRole('menuitem').first().waitFor({ state: 'hidden' })
  await platform(app, 'X')
  assert.equal((await last()).action, 'home')
  await app.setViewportSize({ width: 320, height: 550 })
  await app.waitForFunction(() => window.calls.at(-1).bottom < 0.85)
  const box = await app.locator('.site-frame').boundingBox()
  assert.ok(box.y === 0 && box.width === 320 && box.height >= 450)
  const bar = await app.locator('.bottom-tabs').boundingBox()
  const menu = await button('功能菜单').boundingBox()
  assert.ok(menu.x >= bar.x + bar.width && menu.y >= box.height)
  await menuAction(app, '本机收藏')
  await app.getByText('第一条收藏').click()
  await button('打开原文').click()
  await app.waitForFunction(() => window.calls.at(-1).platform === 'ig')
  await app.setViewportSize({ width: 393, height: 873 })
  await app.waitForFunction(() => window.calls.at(-1).bottom > 0.9)
  assert.deepEqual(await app.evaluate(() => window.calls.filter((req) => req.post).map((req) => req.post)), [
    'https://www.instagram.com/p/abc/',
  ])
  await menuAction(app, '重置本站登录')
  await button('取消').click()
  assert.equal(await app.evaluate(() => window.calls.some((req) => req.action === 'reset')), false)
  await menuAction(app, '重置本站登录')
  await button('确认重置').click()
  await app.getByRole('dialog').waitFor({ state: 'hidden' })
  assert.deepEqual(
    await app.evaluate(() => window.calls.filter((req) => req.action === 'reset').map((req) => req.platform)),
    ['ig'],
  )
  assert.equal((await last()).platform, 'ig')
  await app.evaluate(() => {
    window.shared = '分享 https://x.com/EXAMPLE/status/89?ref=private'
    window.dispatchEvent(new Event('chuan-share'))
  })
  await app.getByRole('dialog').waitFor()
  assert.equal(
    await app.getByPlaceholder('粘贴 Instagram 或 X 链接').inputValue(),
    'https://x.com/example/status/89',
  )
  await button('保存到收藏').click()
  await menuAction(app, '本机收藏')
  await app.getByText('x.com/example/status/89').click()
  await button('删除收藏').click()
  await button('确认删除收藏和备注').click()
  await app.getByText('第一条收藏').waitFor()
  assert.equal(await back(), true)
  await app.getByRole('dialog').waitFor({ state: 'hidden' })
  await app.emulateMedia({ colorScheme: 'dark' })
  await app.evaluate(() => {
    window.noProfiles = true
  })
  await platform(app, 'X')
  await app.getByText(/请更新 Android System WebView/).waitFor()
  await app.evaluate(() => {
    window.noProfiles = false
  })
  await button('重试').click()
  await app.getByRole('alert').waitFor({ state: 'hidden' })
  assert.equal((await last()).platform, 'x')
  await menuAction(app, '关于 Chuan')
  await button('开源许可').click()
  await app.getByText('LICENSE').waitFor()
  // Cold start always follows the actual list order, including when X is first.
  await build({
    mode: 'browser-apk',
    logLevel: 'error',
    build: { outDir },
    plugins: [
      {
        name: 'test-reverse-platforms',
        enforce: 'pre',
        transform(src, id) {
          if (id.endsWith('/src/data/model.ts')) return src.replace("['ig', 'x']", "['x', 'ig']")
        },
      },
    ],
  })
  await app.reload()
  await app.waitForFunction(() => window.calls.some((req) => req.action === 'show'))
  assert.deepEqual(await app.getByRole('tab').allInnerTexts(), ['X', 'Instagram'])
  assert.equal(await selected(), 'X')
  assert.equal((await last()).platform, 'x')
  assert.deepEqual(failed, [])
  console.log(
    'Passed both cold-start orders, platform tabs, overlays, viewport, bookmarks, reset, Android share, profile errors and licenses.',
  )
} finally {
  await browser.close()
}
