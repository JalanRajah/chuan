import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { join } from 'node:path'
import { chromium } from 'playwright'
import { build } from 'vite'
import { testVideo } from './video.mjs'
import { menuAction, platform } from './navigation.mjs'

const source = await readFile('android/app/src/reader/assets/following.js', 'utf8')
const browser = await chromium.launch({
  executablePath: process.env.CHROMIUM_PATH,
  args: ['--disable-webgl'],
})
const options = {
  viewport: { width: 390, height: 844 },
  isMobile: true,
  hasTouch: true,
  locale: 'zh-CN',
  reducedMotion: 'reduce',
}
const web = await browser.newPage(options)
const igHome = 'https://www.instagram.com/?variant=following'
const xHome = 'https://x.com/home'
let html
// All page requests, including images and subresources, stay in this test.
await web.route('**/*', (route) =>
  route.request().isNavigationRequest()
    ? route.fulfill({ contentType: 'text/html', body: '<meta charset=utf-8>' + html })
    : route.abort(),
)
async function load(url, content) {
  html = content
  await web.goto(url)
}
const inspect = (platform, verify = false, maySwitch = true, forYou = false) =>
  web.evaluate('(' + source + ')("' + platform + '",' + verify + ',' + maySwitch + ',' + forYou + ')')

const igNav = '<nav><a href="/direct/inbox/">Messenger</a></nav>'
const igPost = (id, extra = '') =>
  '<article><header><a href="/dawn/"><img width="40" src="https://image.cdninstagram.com/avatar.jpg">dawn</a>' +
  extra +
  '</header><img width="320" src="https://image.cdninstagram.com/photo.jpg"><h1>晨光</h1>' +
  '<a href="/dawn/p/' +
  id +
  '/?ref=tracking"><time datetime="2026-01-01T06:00:00Z">Jan 1</time></a></article>'
const igPage =
  igNav +
  '<header><h1>正在关注</h1></header><main>' +
  igPost('abc') +
  igPost('abc') +
  igPost('ad', '<span>Sponsored</span>') +
  '</main>'
const xNav = '<nav><a href="/notifications">Notifications</a></nav>'
const xPost = (id, extra = '') =>
  '<article data-testid="tweet">' +
  extra +
  '<div data-testid="User-Name"><a href="/Dusk">暮色</a></div><a href="/Dusk/status/' +
  id +
  '">' +
  '<time datetime="2026-01-01T18:00:00Z">18h</time></a><div data-testid="tweetText">晚风</div></article>'
const xPage =
  xNav +
  '<main><div role="tablist"><button role="tab" aria-selected="true">For you</button>' +
  '<button role="tab" aria-selected="false">Following</button></div>' +
  xPost('1') +
  '</main>'
try {
  await load('https://x.com/i/flow/login', '<input type=password>')
  assert.equal((await inspect('x', true)).state, 'expired')
  await load('https://www.instagram.com/challenge/', igPage)
  assert.equal((await inspect('ig', true)).state, 'challenge')
  await load('https://www.instagram.com.invalid/', igPage)
  assert.equal((await inspect('ig', true)).state, 'wait')
  await load(igHome, igNav + '<main>' + igPost('reco', '<h2>Following</h2>') + '</main>')
  assert.equal((await inspect('ig', true)).state, 'signedIn')
  assert.equal((await inspect('ig')).state, 'unsupported')
  await load(
    igHome,
    igNav + igPost('watch', '<button>已关注</button>') + igPost('suggested', '<button>关注</button>'),
  )
  assert.deepEqual(
    (await inspect('ig')).posts.map((p) => p.url),
    ['https://www.instagram.com/p/watch/'],
  )
  await load(igHome, igPage)
  const ig = await inspect('ig')
  assert.equal(ig.state, 'ready')
  assert.equal(ig.posts.length, 1)
  assert.equal(ig.posts[0].url, 'https://www.instagram.com/p/abc/')
  assert.equal(ig.posts[0].text, '晨光')
  assert.equal(ig.posts[0].user.username, 'dawn')
  assert.equal(ig.posts[0].user.avatar, 'https://image.cdninstagram.com/avatar.jpg')
  assert.equal(ig.posts[0].media, 'https://image.cdninstagram.com/photo.jpg')
  await load(xHome, xPage)
  // The SSR markup is visible while the tab's event handler is not attached yet.
  await web.evaluate(() =>
    Object.defineProperty(document, 'readyState', { configurable: true, value: 'interactive' }),
  )
  assert.equal((await inspect('x')).state, 'wait')
  await web.evaluate(() => {
    delete document.readyState
  })
  assert.equal((await inspect('x')).state, 'switch')
  assert.equal((await inspect('x', false, false)).state, 'unselected')
  await web.getByRole('tab', { name: 'Following' }).evaluate((tab) => {
    tab.onclick = () => {
      tab.previousElementSibling.setAttribute('aria-selected', 'false')
      tab.setAttribute('aria-selected', 'true')
    }
  })
  assert.equal((await inspect('x')).state, 'switch')
  assert.equal((await inspect('x', false, false)).state, 'empty')
  await web
    .locator('main')
    .evaluate(
      (main, content) => main.insertAdjacentHTML('beforeend', content),
      xPost('12345678901234567890') +
        xPost('11', '<span>Ad</span>') +
        xPost('12', '<span data-testid="socialContext">Reposted</span>'),
    )
  const x = await inspect('x', false, false)
  assert.equal(x.state, 'ready')
  assert.equal(x.posts.length, 1)
  assert.equal(x.posts[0].url, 'https://x.com/dusk/status/12345678901234567890')
  const followingPage = xPage
    .replace('aria-selected="true">For you', 'aria-selected="false">For you')
    .replace('aria-selected="false">Following', 'aria-selected="true">Following')
  const welcome = '<section><div role="heading">Welcome to X!</div></section>'
  await load(xHome, followingPage.replace(xPost('1'), welcome))
  assert.deepEqual(await inspect('x'), { state: 'ready', posts: [] })
  await load(xHome, followingPage.replace(xPost('1'), welcome + '<div role="progressbar">Loading</div>'))
  assert.equal((await inspect('x')).state, 'wait')
  await load(xHome, followingPage + '<div role="dialog"><button>Continue</button></div>')
  assert.equal((await inspect('x')).state, 'prompt')
  const notice = '<div role="dialog">Updates to our Terms of Service<button>Got it</button></div>'
  await load(xHome, followingPage + notice)
  await web.locator('[role="dialog"] button').evaluate((b) => {
    b.onclick = () => { window.acknowledged = true }
  })
  assert.equal((await inspect('x')).state, 'terms')
  assert.equal((await web.evaluate('(' + source + ')("x",false,false,false,true)')).state, 'terms')
  assert.equal(await web.evaluate(() => window.acknowledged), undefined)
  await web.locator('[role="dialog"]').evaluate((d) => d.remove())
  assert.equal((await inspect('x')).state, 'ready')
  const face = 'https://pbs.twimg.com/profile_images/123/face_normal.jpg'
  const portrait = (handle, url) => '<a role="link" href="/' + handle + '"><img width="40" src="' + url + '"></a>'
  await load(xHome, followingPage.replace(xPost('1'), xPost('1', portrait('Dusk', face))))
  assert.equal((await inspect('x')).posts[0].user.avatar, face)
  await load(xHome, followingPage)
  assert.equal((await inspect('x')).posts.length, 1)
  const recommendations = () => inspect('x', false, true, true)
  assert.equal((await inspect('x', false, false, true)).state, 'unselected')
  await web.getByRole('tab', { name: 'For you' }).evaluate((tab) => {
    tab.onclick = () => {
      tab.nextElementSibling.setAttribute('aria-selected', 'false')
      tab.setAttribute('aria-selected', 'true')
    }
  })
  assert.equal((await recommendations()).state, 'switch')
  assert.equal((await recommendations()).state, 'empty')
  const firstPick = xPost('456', '<span data-testid="socialContext">Popular</span>')
    .replace('晚风', '推荐甲')
    .replace('18:00:00', '08:00:00')
  const secondPick = xPost('789').replace('晚风', '推荐乙')
  await web
    .locator('main')
    .evaluate(
      (el, html) => el.insertAdjacentHTML('beforeend', html),
      firstPick + secondPick + xPost('888', '<span>Ad</span>'),
    )
  const picks = await recommendations()
  assert.deepEqual(
    picks.posts.map((p) => p.text),
    ['推荐甲', '推荐乙'],
  )
  await load(xHome, xPage.replace('For you', '为你推荐').replace('Following', '正在关注'))
  assert.equal((await recommendations()).state, 'ready')
  await load(xHome, xPage.replace('For you', 'Other'))
  assert.equal((await recommendations()).state, 'unsupported')
  // New mobile markup has a semantic wrapper, a timestamp link and no test IDs.
  const when = Date.UTC(2025, 8, 1, 18)
  const postId = ((BigInt(when - 1288834974657) << 22n) + 13n).toString()
  const modern =
    '<div role="article"><article role="none"><div data-post-avatar></div>' +
    portrait('other', face.replace('123', '999')) +
    '<div role="link">' + portrait('river', face.replace('123', '888')) + '</div>' +
    portrait('River', face) +
    '<a href="/river">小河</a><a href="/river">@river</a>' +
    '<a href="/river/status/' +
    postId +
    '" data-base-ui-tooltip-trigger>2h</a>' +
    '<div lang="zh"><span id="body">周末出发</span></div>' +
    '<video poster="https://pbs.twimg.com/amplify_video_thumb/123/img/cover.jpg"></video>' +
    '<div data-engagement-action="reply"></div></article></div>'
  const noLink = modern.replace('/river/status/' + postId, '/river')
  const quote = '<article>' + modern.replaceAll(postId, String(BigInt(postId) + 1n)) + '</article>'
  await load(xHome, xPage.replace(xPost('1'), modern + noLink + quote))
  const mobile = await recommendations()
  assert.equal(mobile.posts.length, 1)
  assert.equal(mobile.posts[0].user.name, '小河')
  assert.equal(mobile.posts[0].user.avatar, face)
  assert.equal(mobile.posts[0].url, 'https://x.com/river/status/' + postId)
  assert.equal(mobile.posts[0].text, '周末出发')
  assert.equal(mobile.posts[0].created_at, when)
  assert.equal(mobile.posts[0].media, 'https://pbs.twimg.com/amplify_video_thumb/123/img/cover.jpg')
  assert.equal(mobile.posts[0].hasVideo, true)
  assert.equal(mobile.posts[0].videoSrc, undefined)
  await load(xHome, xPage.replace(xPost('1'), modern.replace('<video ', '<video src="blob:https://x.com/example" ')))
  assert.equal((await recommendations()).posts[0].videoSrc, undefined)
  await load(igHome, igNav + '<header><h1>正在关注</h1></header>' +
    igPost('clip', '<video src="https://scontent.cdninstagram.com/clip.mp4"></video>'))
  assert.equal((await inspect('ig')).posts[0].videoSrc, 'https://scontent.cdninstagram.com/clip.mp4')
  await load(xHome, followingPage.replace(xPost('1'), modern))
  assert.equal((await inspect('x')).posts[0].url, mobile.posts[0].url)
  console.log('ok: mobile X articles, timestamp, full-length status ID, body, video poster and nested quotes')
  console.log('ok: matching Instagram and X author photos, nested quote exclusion, explicit notice review')
  const list = Array.from({ length: 68 }, (_, i) => xPost(String(i + 1))).join('')
  await load(xHome, '<style>article{height:170px}</style>' + xPage.replace(xPost('1'), list))
  const readWindow = async () => (await recommendations()).posts.map((p) => p.url)
  const advance = () => web.evaluate('(' + source + ')("x",false,false,true,true)')
  const firstWindow = await readWindow()
  assert.equal(firstWindow.length, 20)
  let lastWindow = firstWindow
  const allLinks = new Set(firstWindow)
  for (let i = 0; i < 15; i++) {
    if ((await advance()).state === 'edge') break
    const batch = await readWindow()
    assert.ok(batch.some((link) => lastWindow.includes(link)))
    batch.forEach((link) => allLinks.add(link))
    lastWindow = batch
  }
  assert.equal(allLinks.size, 68)
  assert.equal((await advance()).state, 'edge')
  await load(xHome, xPage.replace(xPost('1'), '<div style="height:400px;overflow-y:auto">' + list + '</div>'))
  assert.equal((await advance()).state, 'moved')
  assert.equal(await web.evaluate(() => window.scrollY), 0)
  assert.ok(await web.evaluate(() => document.querySelector('article').parentElement.scrollTop > 0))
  console.log('ok: overlapping windows, long feeds, nested scrollers and end of timeline')
  await load(igHome, igPage)
  assert.equal((await inspect('ig', false, true, true)).state, 'unsupported')
  console.log('ok: X hydration, delayed switch, confirmed selection, empty feed and blocking dialog')
  console.log(
    'ok: isolated rendered pages, login, challenge, tab change, stale posts, ads, reposts, deduplication',
  )

  // Run the actual Android-mode bundle against a test-only bridge. No accounts,
  // driver hooks, or simulated content are added to the APK.
  const outDir = 'test-results/following-app'
  await build({ mode: 'android', logLevel: 'error', build: { outDir } })
  const app = await browser.newPage(options)
  app.setDefaultTimeout(6000)
  const errors = []
  app.on('pageerror', (error) => errors.push(error.message))
  const origin = 'https://appassets.androidplatform.net'
  const avatarId = 'a1234567-0000-4000-8000-012345678900'
  const brokenId = 'b1234567-0000-4000-8000-012345678900'
  await app.route('**/*', async (route) => {
    const url = new URL(route.request().url())
    if (url.origin !== origin) return route.abort()
    if (url.pathname === '/following-media/' + avatarId)
      return route.fulfill({ path: 'fixtures/photos/woods.webp' })
    if (url.pathname === '/following-media/' + brokenId) return route.fulfill({ status: 403 })
    if (!url.pathname.startsWith('/assets/www/')) return route.abort()
    return route.fulfill({ path: join(outDir, url.pathname.slice('/assets/www/'.length)) })
  })
  await app.addInitScript(
    ({ ig, x, picks }) => {
      const state = JSON.parse(
        localStorage.test || '{"saved":[],"sessions":{},"sources":{},"demo":false,"textOnly":false}',
      )
      window.reads = { ig: 0, x: 0 }
      window.emptyX = sessionStorage.emptyX === 'true'
      sessionStorage.removeItem('emptyX')
      window.pageRequests = []
      window.ChuanNative = {
        postMessage(raw) {
          const { id, op, platform, record, forYou, key, enabled, after, retain, prompt } = JSON.parse(raw)
          let value = true,
            error,
            blocked
          if (op === 'init') value = state
          else if (op === 'takeShare') value = ''
          else if (op === 'login') {
            if (window.cancel) value = false
            else state.sessions[platform] = true
          } else if (op === 'review') {
            if (!state.sessions[platform]) throw Error('review requires an active session')
            if (window.dialog) {
              if (prompt !== window.dialog) throw Error('review opened a different page')
              window.dialogVisits = (window.dialogVisits || 0) + 1
              value = !window.cancel
              if (value) window.dialog = undefined
            }
            window.reviewed = platform
            window.emptyX = false
          } else if (op === 'logout') delete state.sessions[platform]
          else if (op === 'put') state.saved.push(record)
          else if (op === 'prefs' && key === 'xForYou') state.xForYou = enabled
          else if (op === 'timeline') {
            window.reads[platform]++
            if (platform === 'ig' && forYou) throw Error('unexpected Instagram feed switch')
            if (!state.sessions[platform]) throw Error('read after logout')
            if (platform === 'x' && window.expired) error = '登录已过期，请重新登录'
            const rows = platform === 'x' ? (window.emptyX ? [] : forYou ? picks : x) : ig
            value = { posts: rows, cursor: '' }
            if (window.fresh && platform === 'x' && forYou) {
              value.posts = [{ ...picks[0], text: '新推荐', url: 'https://x.com/user/status/881' }, ...rows]
            }
            if (platform === 'x' && window.dialog) {
              blocked = window.dialog
              error = '服务条款更新通知'
            } else if (window.pagination && platform === 'x' && forYou) {
              const row = (i) => ({
                ...picks[0],
                text: '追加测试 ' + i,
                url: 'https://x.com/demo/status/' + i,
              })
              if (after) {
                window.pageRequests.push(after)
                if (after === 'initial') {
                  value = { posts: [row(8), row(9)], cursor: 'overlap' }
                } else if (after === 'overlap') {
                  value = {
                    posts: [
                      { ...row(9), url: 'https://x.com/renamed/status/9' },
                      row(10),
                      row(10),
                      row(11),
                      row(12),
                    ],
                    cursor: 'second',
                  }
                } else if (window.pageRequests.length === 3) error = '临时网络故障'
                else value = { posts: [row(12), row(13), row(14)], cursor: '' }
              } else {
                value = {
                  posts: Array.from({ length: 9 }, (_, i) => row(i + 1)),
                  cursor: retain || 'initial',
                }
              }
            }
          } else throw Error('unexpected operation ' + op)
          localStorage.test = JSON.stringify(state)
          const reply = () => this.onmessage({ data: JSON.stringify({ id, value, error, prompt: blocked }) })
          if (op === 'timeline' && window.hold === platform) {
            window.hold = ''
            window.releaseRead = reply
          } else queueMicrotask(reply)
        },
      }
    },
    {
      ig: ig.posts, x: x.posts,
      picks: picks.posts.map((p, i) => ({ ...p, user: { ...p.user, avatar: i ? brokenId : avatarId } })),
    },
  )
  const go = (name) => menuAction(app, name)
  const click = (name) => app.getByRole('button', { name, exact: true }).click()
  const open = async (name) => {
    await go('来源')
    await app.locator('.source-row').filter({ hasText: name }).click()
  }
  const posts = app.locator('article:visible .caption')
  await app.clock.install()
  await app.goto(origin + '/assets/www/index.html')
  await platform(app, 'Instagram')
  await app.getByRole('tab', { name: 'Instagram', exact: true }).tap()
  await app.getByText('请先连接 Instagram', { exact: true }).waitFor()
  await platform(app, '全部')
  assert.equal(await app.locator('.toast').count(), 0)
  assert.deepEqual(await app.evaluate(() => window.reads), { ig: 0, x: 0 })
  await open('Instagram')
  await app.screenshot({ path: 'test-results/following-login.png' })
  await app.evaluate(() => {
    window.cancel = true
  })
  await click('登录 Instagram')
  await app.getByRole('dialog').waitFor()
  await app.evaluate(() => {
    window.cancel = false
  })
  await click('登录 Instagram')
  await posts.first().waitFor()
  assert.deepEqual(await posts.allInnerTexts(), ['晨光'])
  await open('X')
  await click('登录 X')
  await posts.nth(2).waitFor()
  assert.deepEqual(await posts.allInnerTexts(), ['推荐乙', '推荐甲', '晨光'])
  for (const width of [320, 360, 390, 412]) {
    await app.setViewportSize({ width, height: 844 })
    const bounds = await app.evaluate(() => {
      const box = (selector) => document.querySelector(selector).getBoundingClientRect()
      const platform = box('.bottom-tabs')
      const mode = box('.timeline-choice')
      const trigger = box('.app-menu-trigger')
      return {
        first: box('article').top,
        overlap: box('.brand').right > mode.left || mode.right > trigger.left,
        aligned: Math.abs(trigger.top + trigger.height / 2 - mode.top - mode.height / 2) < 2,
        bottom: platform.bottom <= innerHeight && platform.top > innerHeight - 100,
        overflow: document.documentElement.scrollWidth > innerWidth,
      }
    })
    assert.ok(bounds.first <= 68 && bounds.aligned && bounds.bottom && !bounds.overlap && !bounds.overflow, 'filters ' + width)
  }
  await app.setViewportSize(options.viewport)
  console.log('ok: top timeline, overflow menu and bottom platforms fit at 320–412 px')
  await click('功能菜单')
  await app.getByRole('menuitem', { name: '来源' }).waitFor()
  assert.equal(await app.evaluate(() => window.chuanBack()), true)
  await app.getByRole('menu').waitFor({ state: 'hidden' })
  const igReads = await app.evaluate(() => window.reads.ig)
  await platform(app, 'X')
  assert.deepEqual(await posts.allInnerTexts(), ['推荐甲', '推荐乙'])
  await app.waitForFunction(() => document.querySelector('.portrait img')?.naturalWidth > 0)
  const portraits = app.locator('article:visible .portrait')
  assert.equal(await portraits.first().locator('img').getAttribute('src'), '/following-media/' + avatarId)
  await portraits.nth(1).getByText('暮', { exact: true }).waitFor()
  assert.equal(await portraits.nth(1).locator('img').count(), 0)
  assert.equal(await portraits.nth(1).locator('span').first().innerText(), '暮')
  console.log('ok: native-only avatar ID, loaded author photo and broken-image initial fallback')
  await app.screenshot({ path: 'test-results/x-recommendations.png' })
  await platform(app, 'Instagram')
  assert.equal(await app.getByRole('button', { name: '为你推荐' }).count(), 0)
  await platform(app, 'X')
  await click('正在关注')
  await app.getByText('晚风', { exact: true }).waitFor()
  assert.deepEqual(await posts.allInnerTexts(), ['晚风'])
  const followingReads = await app.evaluate(() => window.reads.x)
  await app.getByRole('tab', { name: 'X', exact: true }).tap()
  await app.getByText('已刷新', { exact: true }).waitFor()
  assert.equal(await app.evaluate(() => window.reads.x), followingReads + 1)
  assert.deepEqual(await posts.allInnerTexts(), ['晚风'])
  assert.equal(await app.evaluate(() => window.reads.ig), igReads)
  await platform(app, '全部')
  await posts.nth(1).waitFor()
  assert.deepEqual(await posts.allInnerTexts(), ['晚风', '晨光'])
  await app.getByRole('button', { name: '收藏动态' }).first().click()
  await app.getByText('已保存到本机收藏').waitFor()
  await app.reload()
  await posts.nth(1).waitFor()
  assert.equal(await app.getByRole('button', { name: '正在关注' }).getAttribute('aria-pressed'), 'true')
  assert.deepEqual(await posts.allInnerTexts(), ['晚风', '晨光'])
  await app.clock.fastForward(301000)
  await app.waitForFunction(() => window.reads.x >= 2 && window.reads.ig >= 2)
  await app.evaluate(() => {
    sessionStorage.emptyX = 'true'
  })
  await app.reload()
  await platform(app, 'X')
  await app.getByText('X 关注页暂无帖子').waitFor()
  await click('打开 X 首页')
  await posts.first().waitFor()
  assert.equal(await app.evaluate(() => window.reviewed), 'x')
  assert.deepEqual(await posts.allInnerTexts(), ['晚风'])
  await platform(app, '全部')
  await click('为你推荐')
  await app.getByText('推荐甲', { exact: true }).waitFor()
  await app.reload()
  await posts.nth(2).waitFor()
  assert.deepEqual(await posts.allInnerTexts(), ['推荐乙', '推荐甲', '晨光'])
  console.log('ok: X For You, multilingual tabs, ranking, independent switching and saved preference')
  const reads = () => app.evaluate(() => ({ ...window.reads }))
  const tapTab = (name) => app.getByRole('tab', { name, exact: true }).tap()
  const initial = await reads()
  await tapTab('X')
  assert.deepEqual(await reads(), initial)
  const box = await app.getByRole('tab', { name: 'X', exact: true }).boundingBox()
  const cx = box.x + box.width / 2, cy = box.y + box.height / 2
  await app.mouse.move(cx, cy)
  await app.mouse.down()
  await app.mouse.move(cx - 25, cy)
  await app.mouse.move(cx, cy)
  await app.mouse.up()
  assert.deepEqual(await reads(), initial)
  await app.evaluate(() => { window.hold = 'x'; window.fresh = true })
  await tapTab('X')
  await app.getByText('正在刷新…', { exact: true }).waitFor()
  await tapTab('X')
  assert.deepEqual(await reads(), { ...initial, x: initial.x + 1 })
  assert.deepEqual(await posts.allInnerTexts(), ['推荐甲', '推荐乙'])
  await app.evaluate(() => window.releaseRead())
  await app.getByText('新增 1 条动态').waitFor()
  assert.deepEqual(await posts.allInnerTexts(), ['新推荐', '推荐甲', '推荐乙'])
  await tapTab('Instagram')
  assert.equal(await app.locator('.toast').count(), 0)
  await tapTab('Instagram')
  await app.getByText('已刷新', { exact: true }).waitFor()
  assert.deepEqual(await reads(), { ig: initial.ig + 1, x: initial.x + 1 })
  await tapTab('全部')
  await tapTab('全部')
  assert.deepEqual(await reads(), { ig: initial.ig + 2, x: initial.x + 2 })
  assert.equal((await posts.allInnerTexts()).length, 4)
  await app.clock.fastForward(120000)
  await tapTab('X')
  await tapTab('X')
  await app.clock.fastForward(181000)
  assert.deepEqual(await reads(), { ig: initial.ig + 3, x: initial.x + 3 })
  await app.evaluate(() => { window.hold = 'x' })
  await tapTab('X')
  await app.getByText('正在刷新…', { exact: true }).waitFor()
  await tapTab('Instagram')
  await app.evaluate(() => window.releaseRead())
  assert.deepEqual(await posts.allInnerTexts(), ['晨光'])
  assert.equal(await app.locator('.toast').count(), 0)
  await app.reload()
  await posts.nth(2).waitFor()
  console.log('ok: reselect X, Instagram and all, coalesced reads, no refresh on switch or drag, deduped head')
  await open('X')
  await click('打开 X 首页')
  await posts.nth(1).waitFor()
  await app.evaluate(() => { window.dialog = 'head-page' })
  await go('刷新动态')
  await app.locator('.notice').filter({ hasText: '点击查看' }).click()
  await app.locator('.notice').waitFor({ state: 'hidden' })
  await app.getByText('推荐甲', { exact: true }).waitFor()
  assert.equal(await app.evaluate(() => window.dialogVisits), 1)
  await app.evaluate(() => { window.dialog = 'source-review-page' })
  await go('刷新动态')
  await app.locator('.notice').filter({ hasText: '点击查看' }).waitFor()
  await open('X')
  await click('打开 X 首页')
  await app.getByText('推荐甲', { exact: true }).waitFor()
  assert.equal(await app.evaluate(() => window.dialogVisits), 2)
  await app.evaluate(() => {
    window.pagination = true
  })
  await go('刷新动态')
  await platform(app, 'X')
  await app.getByText('追加测试 9', { exact: true }).waitFor()
  const before = await posts.allInnerTexts()
  const scrollBottom = async () => {
    await app.evaluate(() => {
      window.scrollTo(0, document.documentElement.scrollHeight)
      for (let i = 0; i < 8; i++) window.dispatchEvent(new Event('scroll'))
    })
  }
  await app.evaluate(() => {
    window.dialog = 'initial'
    window.cancel = true
  })
  await scrollBottom()
  const showPrompt = app.getByRole('button', { name: /服务条款更新通知.*点击查看/ })
  await showPrompt.waitFor()
  const offset = await app.evaluate(() => window.scrollY)
  await showPrompt.click()
  assert.equal(await app.evaluate(() => window.dialogVisits), 3)
  assert.deepEqual(await posts.allInnerTexts(), before)
  assert.deepEqual(await app.evaluate(() => window.pageRequests), [])
  await app.evaluate(() => { window.cancel = false })
  await showPrompt.click()
  await app.getByText('追加测试 12', { exact: true }).waitFor()
  assert.equal(await app.evaluate(() => window.dialogVisits), 4)
  assert.equal(await app.evaluate(() => window.scrollY), offset)
  console.log('ok: review the interrupted page, cancel safely, resume at the same scroll position')
  assert.deepEqual(await posts.allInnerTexts(), [...before, '追加测试 10', '追加测试 11', '追加测试 12'])
  assert.deepEqual(await app.evaluate(() => window.pageRequests), ['initial', 'overlap'])
  await scrollBottom()
  await app.getByText('临时网络故障', { exact: false }).waitFor()
  assert.equal((await posts.allInnerTexts()).length, before.length + 3)
  await app.getByRole('button', { name: /点击重试/ }).click()
  await app.getByText('追加测试 14', { exact: true }).waitFor()
  const complete = await posts.allInnerTexts()
  assert.equal(complete.length, before.length + 5)
  assert.equal(new Set(complete).size, complete.length)
  assert.deepEqual(await app.evaluate(() => window.pageRequests), ['initial', 'overlap', 'second', 'second'])
  await app.getByText('已显示本次读取的全部动态').waitFor()
  const readingY = await app.evaluate(() => window.scrollY)
  assert.ok(readingY > 0)
  await platform(app, 'Instagram')
  assert.deepEqual(await posts.allInnerTexts(), ['晨光'])
  await platform(app, 'X')
  assert.equal(await app.evaluate(() => window.scrollY), readingY)
  assert.deepEqual(await posts.allInnerTexts(), complete)
  const igBeforeRetap = (await reads()).ig
  await tapTab('X')
  await app.getByRole('button', { name: '加载更多', exact: true }).waitFor()
  assert.equal(await app.evaluate(() => scrollY), 0)
  assert.equal((await reads()).ig, igBeforeRetap)
  assert.deepEqual(await posts.allInnerTexts(), complete)
  await click('正在关注')
  await app.getByText('晚风', { exact: true }).waitFor()
  await click('为你推荐')
  await app.getByText('追加测试 14', { exact: true }).waitFor()
  assert.deepEqual(await posts.allInnerTexts(), complete)
  const previousReads = await reads()
  await app.evaluate(() => { window.hold = 'x' })
  await scrollBottom()
  await app.getByText('正在加载更多…', { exact: true }).waitFor()
  await tapTab('X')
  await tapTab('X')
  assert.deepEqual(await reads(), { ...previousReads, x: previousReads.x + 1 })
  await app.evaluate(() => window.releaseRead())
  await app.getByText('已刷新', { exact: true }).waitFor()
  assert.equal((await reads()).x, previousReads.x + 3) // Two overlapping pages, then one head read.
  assert.deepEqual(await posts.allInnerTexts(), complete)
  assert.equal(await app.evaluate(() => scrollY), 0)
  console.log('ok: refresh waits for pending pagination and returns to the top without duplicates')
  await platform(app, '全部')
  console.log(
    'ok: automatic paging, scroll bursts, stable IDs, retry, exhausted page, refresh and tab retention',
  )
  await app.evaluate(() => {
    window.expired = true
  })
  await go('刷新动态')
  await app.getByText('X · 登录已过期', { exact: false }).waitFor()
  assert.deepEqual(await posts.allInnerTexts(), ['晨光'])
  await open('X')
  await click('退出登录')
  await click('确认退出本机登录')
  await app.getByRole('dialog').waitFor({ state: 'hidden' })
  await go('首页')
  await posts.first().waitFor()
  assert.deepEqual(await posts.allInnerTexts(), ['晨光'])
  const state = await app.evaluate(() => JSON.parse(localStorage.test))
  assert.deepEqual(state.sessions, { ig: true })
  assert.equal(state.saved[0].key, x.posts[0].url)
  assert.deepEqual(errors, [])
  console.log(
    'ok: Android UI 390x844, cancel, dual login, merge, reload, timed refresh, expiry, logout, bookmarks',
  )
  await testVideo(browser, options, outDir, origin)
} finally {
  await browser.close()
}
