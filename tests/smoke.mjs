import { chromium } from 'playwright'
import { preview } from 'vite'
import { mkdirSync } from 'node:fs'
import a from 'node:assert/strict'
import { menuAction, platform } from './navigation.mjs'
mkdirSync('test-results', { recursive: true })
const b = await chromium.launch({
  executablePath: process.env.CHROMIUM_PATH,
  args: ['--disable-webgl'],
})
const server = await preview({ preview: { host: '127.0.0.1', port: 4184, open: false } })
const p = await b.newPage({
  viewport: { width: 375, height: 800 },
  isMobile: true,
  hasTouch: true,
  locale: 'zh-CN',
  reducedMotion: 'reduce',
})
p.setDefaultTimeout(8500)
const errors = [],
  requests = []
p.on('pageerror', (e) => errors.push(e.message))

const snap = (name) => p.screenshot({ path: 'test-results/' + name + '.png' })
const role = (role, name, exact = true) => p.getByRole(role, { name, exact })
const btn = (name, exact = true) => role('button', name, exact)
const click = async (name, exact = true) => btn(name, exact).click()
const go = (name) => menuAction(p, name)
const checkText = async (text) => {
  await p.getByText(text, { exact: false }).filter({ visible: true }).first().waitFor({ state: 'visible' })
}
const visible = async () => p.locator('article:visible').count()
const closed = () => p.getByRole('dialog').waitFor({ state: 'hidden' })
const storage = () => p.evaluate(() => JSON.parse(localStorage.getItem('chuan.v1')))
try {
  let failX = false
  await p.route('https://sample.test/**', async (r) => {
    const req = r.request(),
      path = new URL(req.url()).pathname
    requests.push(path)
    a.equal(req.method(), 'GET')
    a.equal(req.headers().cookie, undefined)
    const json =
      path === '/ig'
        ? {
            body: {
              items: [
                {
                  code: 'hello',
                  text: '授权样例 IG <b>纯文本</b>',
                  user: { username: 'mock' },
                  _sample: { image: 'moraine' },
                },
              ],
            },
          }
        : path === '/x'
          ? { data: [{ id: '123', text: '授权样例 X', user: { username: 'tester' } }] }
          : { other: [] }
    await r.fulfill({
      status: path === '/x' && failX ? 429 : 200,
      json,
      headers: { 'access-control-allow-origin': '*' },
    })
  })
  await p.goto(server.resolvedUrls.local[0])
  await checkText('山野来信')
  await p.locator('img').evaluateAll((imgs) => Promise.all(imgs.map((i) => i.decode())))
  a.equal(await visible(), 4)
  a.equal(await p.locator('img').evaluateAll((imgs) => imgs.every((i) => i.complete && i.naturalWidth)), true)
  await snap('home')
  a.deepEqual(await p.getByRole('tab').allInnerTexts(), ['全部', 'Instagram', 'X'])
  a.equal(await p.getByRole('menu').count(), 0)
  a.equal(await btn('功能菜单').getAttribute('aria-haspopup'), 'menu')
  await btn('功能菜单').tap()
  await role('menuitem', '来源').waitFor()
  a.deepEqual(await p.getByRole('menuitem').allInnerTexts(), ['来源', '收藏', '我的', '导入链接', '显示设置'])
  await p.keyboard.press('Escape')
  await p.getByRole('menu').waitFor({ state: 'hidden' })
  await p.waitForFunction(() => document.activeElement?.getAttribute('aria-label') === '功能菜单')
  await platform(p, 'X')
  a.equal(await visible(), 2)
  await platform(p, 'Instagram')
  a.equal(await visible(), 2)
  await platform(p, '全部')
  a.equal(await visible(), 4)
  await role('tab', '全部').tap()
  await checkText('当前为示例模式')
  a.equal(requests.length, 0)
  await btn('收藏动态').first().click()
  await checkText('已保存到本机收藏')
  await go('收藏')
  await checkText('山野来信')
  await platform(p, 'X')
  await checkText('还没有收藏')
  await click('返回首页')
  a.equal(await role('tab', '全部').getAttribute('aria-selected'), 'true')
  await go('收藏')
  a.equal(await role('tab', 'X').getAttribute('aria-selected'), 'true')
  await go('导入链接')
  await p.getByPlaceholder('粘贴 Instagram 或 X 链接').fill('https://x.com.invalid.org/u/status/3')
  await click('检查链接')
  await checkText('请提供有效')
  await p
    .getByPlaceholder('粘贴 Instagram 或 X 链接')
    .fill('分享 https://twitter.com/abc/status/789?utm=test')
  await p.getByPlaceholder('给这条收藏起个名字').fill('收藏标题')
  await p.getByPlaceholder('旅行、摄影').fill('旅行')
  await p.getByPlaceholder('写下想保留的内容').fill('备注测试')
  await snap('editor')
  await click('保存到收藏')
  await closed()
  a.equal((await storage()).saved[0].key, 'https://x.com/abc/status/789')
  await p.reload()
  await go('收藏')
  await checkText('收藏标题')
  await go('导入链接')
  await p.getByPlaceholder('粘贴 Instagram 或 X 链接').fill('https://x.com/abc/status/789')
  await checkText('已收藏此链接')
  await p.getByPlaceholder('给这条收藏起个名字').fill('修改过的标题')
  await click('保存修改')
  await closed()
  a.equal((await storage()).saved.length, 2)
  await snap('library')
  await click('修改过的标题', false)
  await click('删除收藏')
  await click('确认删除收藏和备注')
  await closed()
  a.equal((await storage()).saved.length, 1)
  console.log('ok: feeds, filters, bookmark, link validation, edit, dedupe, persistent storage, delete')
  await go('首页')
  await go('显示设置')
  await role('switch', '纯文字阅读', false).click()
  await click('关闭')
  a.equal(await p.locator('.post-photo:visible').count(), 0)
  await go('来源')
  await click('Instagram', false)
  a.equal(await btn('登录 Instagram').isDisabled(), true)
  await click('自定义接口')
  const url = p.getByPlaceholder('https://example.org/feed.json')
  await url.fill('http://sample.test/ig')
  await click('测试并保存')
  await checkText('仅支持 HTTPS 地址')
  a.equal(requests.length, 0)
  await url.fill('https://sample.test/bad')
  await click('测试并保存')
  await checkText('未找到 items')
  a.deepEqual((await storage()).sources, {})
  await p.locator('summary').click()
  await snap('config')
  await url.fill('https://sample.test/ig')
  await p.getByPlaceholder('例如 result.feed', { exact: false }).fill('body')
  await click('测试并保存')
  await closed()
  await checkText('授权样例 IG')
  a.equal(await visible(), 1)
  a.equal(await p.locator('.post-photo:visible').count(), 0)
  a.equal(await p.locator('.caption b:visible').count(), 0)
  a.equal((await storage()).demo, false)
  a.deepEqual(requests, ['/bad', '/ig'])
  await go('来源')
  await click('X 未配置接口', false)
  a.equal(await btn('登录 X').isDisabled(), true)
  await click('自定义接口')
  await url.fill('https://sample.test/x')
  await click('测试并保存')
  await closed()
  await checkText('授权样例 X')
  await checkText('授权样例 IG')
  a.equal(await visible(), 2)
  await p.reload()
  await checkText('授权样例 X')
  await checkText('授权样例 IG')
  const base = requests.length
  await platform(p, 'Instagram')
  a.equal(requests.length, base)
  await role('tab', 'Instagram').tap()
  await p.getByText('已刷新', { exact: true }).waitFor()
  a.deepEqual(requests.slice(base), ['/ig'])
  await platform(p, 'X')
  await role('tab', 'X').press('Enter')
  await p.waitForFunction(() => document.querySelector('.toast')?.textContent === '已刷新')
  a.deepEqual(requests.slice(base), ['/ig', '/x'])
  await go('收藏')
  await role('tab', 'X').tap()
  await role('tab', 'X').tap()
  a.deepEqual(requests.slice(base), ['/ig', '/x'])
  await click('返回首页')
  await platform(p, '全部')
  a.equal(await visible(), 2)
  console.log('ok: active platform refresh via tap and keyboard, no request from demo or saved filters')
  await btn('收藏动态').first().click()
  await checkText('已保存到本机收藏')
  a.equal(JSON.stringify(await storage()).includes('授权样例'), false)
  failX = true
  await go('刷新动态')
  await checkText('HTTP 429')
  a.equal(await visible(), 1)
  await snap('partial')
  await go('来源')
  await click('X sample.test', false)
  await click('移除接口')
  await click('确认移除接口')
  await closed()
  a.equal((await storage()).sources.x, undefined)
  console.log('ok: source TLS policy, validation, path, save, relaunch, refresh, partial error, disconnect')
  await role('switch', '示例模式', false).click()
  await go('首页')
  a.equal(await visible(), 4)
  await go('我的')
  await click('清空收藏')
  await click('确认清空')
  await closed()
  a.equal((await storage()).saved.length, 0)
  await go('首页')
  for (const width of [320, 390, 608, 825]) {
    await p.setViewportSize({ width, height: width > 600 ? 390 : 740 })
    a.ok(await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'overflow ' + width)
  }
  await role('tab', '全部').focus()
  await p.keyboard.press('ArrowRight')
  await p.waitForTimeout(150)
  const selected = role('tab', 'Instagram')
  a.equal(await selected.getAttribute('aria-selected'), 'true')
  // The Android lens can leave :focus-visible on a tab after a touch. The
  // keyboard uses the component's inset ring, never the app's outer outline.
  const focusStyle = () => selected.evaluate((el) => {
    const style = getComputedStyle(el)
    return {
      focused: el.matches(':focus-visible'),
      outline: style.outlineStyle,
      inset: style.boxShadow.includes('2px inset'),
    }
  })
  a.deepEqual(await focusStyle(), { focused: true, outline: 'none', inset: true })
  // The WebGL-free test browser skips the lens's pointer tracking.
  const bar = p.getByRole('tablist', { name: '平台切换' })
  await bar.evaluate((el) => el.setAttribute('data-glass-pointed', ''))
  a.deepEqual(await focusStyle(), { focused: true, outline: 'none', inset: false })
  await bar.evaluate((el) => el.removeAttribute('data-glass-pointed'))
  console.log('ok: GlassTabBar touch has no outline, keyboard keeps its inset focus ring')
  a.deepEqual(errors, [])
  console.log('ok: demo, preferences, clearing, no overflow, keyboard, no uncaught errors')
} catch (e) {
  console.error(e)
  console.log((await p.locator('body').innerText()).slice(0, 400))
  await snap('error')
  process.exitCode = 1
} finally {
  await b.close()
  await server.close()
}
