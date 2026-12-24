import assert from 'node:assert/strict'
import { join } from 'node:path'
import { menuAction } from './navigation.mjs'

// A short silent canvas recording exercises Chromium's actual decoder and
// controls. Nothing from a platform session is recorded or persisted.
async function silentClip(page) {
  const bytes = await page.evaluate(async () => {
    const canvas = document.createElement('canvas')
    canvas.width = 320
    canvas.height = 210
    const ctx = canvas.getContext('2d')
    const stream = canvas.captureStream(12)
    const recorder = new MediaRecorder(stream, { mimeType: 'video/webm;codecs=vp8' })
    const chunks = []
    recorder.ondataavailable = (e) => chunks.push(e.data)
    const done = new Promise((resolve) => { recorder.onstop = resolve })
    recorder.start()
    for (let i = 0; i < 14; i++) {
      ctx.fillStyle = '#32456b'
      ctx.fillRect(0, 0, canvas.width, canvas.height)
      ctx.fillStyle = '#bedbff'
      ctx.fillRect(20, 100, (i + 1) * 20, 10)
      await new Promise((resolve) => setTimeout(resolve, 90))
    }
    recorder.stop()
    await done
    stream.getTracks().forEach((track) => track.stop())
    return [...new Uint8Array(await new Blob(chunks).arrayBuffer())]
  })
  return Buffer.from(bytes)
}

export async function testVideo(browser, options, outDir, origin) {
  const page = await browser.newPage(options)
  page.setDefaultTimeout(7000)
  const errors = []
  const requests = []
  page.on('pageerror', (error) => errors.push(error.message))
  const body = await silentClip(page)
  await page.route('**/*', (route) => {
    const url = new URL(route.request().url())
    if (url.origin !== origin) {
      errors.push('unexpected third-party request')
      return route.abort()
    }
    if (url.pathname.startsWith('/assets/www/'))
      return route.fulfill({ path: join(outDir, url.pathname.slice('/assets/www/'.length)) })
    if (!url.pathname.startsWith('/following-video/')) return route.abort()
    requests.push(url.pathname)
    return route.fulfill({ status: 200, contentType: 'video/webm', body })
  })
  await page.addInitScript(() => {
    const posts = Array.from({ length: 15 }, (_, i) => ({
      url: 'https://x.com/sample/status/' + (i + 1),
      user: { name: '山川', username: 'sample' },
      text: '视频测试 ' + i,
      created_at: Date.UTC(2026, 0, 1),
      video: [3, 6, 7].includes(i)
        ? '11111111-1111-4444-8888-11111111111' + i + '/index.mp4'
        : 'https://example.org/untrusted.mp4',
    }))
    window.ChuanNative = {
      postMessage(raw) {
        const { id, op, platform } = JSON.parse(raw)
        let value = true
        if (op === 'init') value = { saved: [], sessions: { x: true, ig: true }, sources: {}, demo: false, textOnly: false }
        if (op === 'timeline') {
          if (platform === 'ig') {
            window.igReads = (window.igReads || 0) + 1
            const reel = { url: 'https://www.instagram.com/reel/clip/', text: 'IG 视频测试', created_at: 1 }
            if (window.igReads >= 2) reel.video = '22222222-2222-4444-8888-222222222222/index.mp4'
            value = { posts: [reel], cursor: '' }
          } else value = { posts, cursor: '' }
        }
        if (op === 'takeShare') value = ''
        queueMicrotask(() => this.onmessage({ data: JSON.stringify({ id, value }) }))
      },
    }
  })
  await page.goto(origin + '/assets/www/index.html')
  const clips = page.locator('.section-panel .post-video')
  const center = (i) => clips.nth(i).evaluate((c) => c.scrollIntoView({ block: 'center' }))
  const playing = async (selector = '.post-video') => {
    await page.waitForFunction((sel) => {
      const v = document.querySelector(sel + ' video')
      return v && !v.paused && v.readyState >= 2 && v.currentTime > 0
    }, selector)
    assert.equal(await page.locator('video').count(), 1)
  }
  const press = (name) => page.getByRole('button', { name, exact: true }).first().click()
  await clips.nth(2).waitFor()
  assert.equal(await clips.count(), 3)
  await center(0)
  await playing()
  assert.equal(await page.locator('video').evaluate((v) => v.muted), true)
  await press('开启声音')
  assert.equal(await page.locator('video').evaluate((v) => v.muted), false)
  await press('暂停视频')
  assert.equal(await page.locator('video').evaluate((v) => v.paused), true)
  await clips.first().getByRole('button', { name: '播放视频', exact: true }).click()
  await playing()
  const before = await page.evaluate(() => scrollY)
  await press('全屏播放')
  await press('退出全屏')
  await page.waitForFunction((y) => !document.fullscreenElement && Math.abs(scrollY - y) < 2, before)
  await playing()
  await page.evaluate(() => { window.previousClip = document.querySelector('video') })
  await center(1)
  await center(2)
  await playing('.section-panel article:nth-of-type(8) .post-video')
  assert.deepEqual(await page.evaluate(() => [
    window.previousClip.paused, window.previousClip.muted, window.previousClip.isConnected,
    document.querySelector('video').muted,
  ]), [true, true, false, true])
  await page.screenshot({ path: 'test-results/video-controls.png' })
  await page.evaluate(() => window.dispatchEvent(new Event('chuan-pause')))
  await page.locator('video').waitFor({ state: 'detached' })
  await page.evaluate(() => window.dispatchEvent(new Event('chuan-resume')))
  await playing()
  await page.getByText('视频测试 7', { exact: true }).click()
  await playing('dialog .post-video')
  await page.evaluate(() => window.chuanBack())
  await playing('.section-panel .post-video')
  const instagram = page.getByRole('tab', { name: 'Instagram', exact: true })
  await instagram.tap()
  await page.getByText('IG 视频测试', { exact: true }).waitFor()
  assert.equal(await clips.count(), 0)
  await instagram.tap()
  await playing()
  assert.equal(await page.locator('article:visible').count(), 1)
  assert.equal(await page.locator('video').evaluate((video) => video.muted), true)
  assert.equal(await page.evaluate(() => window.igReads), 2)
  await page.getByRole('tab', { name: '全部', exact: true }).tap()
  await playing('.section-panel article:nth-of-type(8) .post-video')
  console.log('ok: Instagram refresh upgrades an existing post to one auto-playing muted video')
  const scrollBefore = await page.evaluate(() => scrollY)
  await menuAction(page, '来源')
  await page.locator('video').waitFor({ state: 'detached' })
  await page.getByRole('button', { name: '返回首页' }).click()
  await page.waitForFunction((y) => Math.abs(scrollY - y) < 2, scrollBefore)
  await menuAction(page, '显示设置')
  await page.getByRole('switch', { name: /纯文字阅读/ }).click()
  await page.evaluate(() => window.chuanBack())
  await clips.first().waitFor({ state: 'detached' })
  assert.equal(await page.locator('video').count(), 0)
  assert.ok(requests.length >= 2)
  assert.deepEqual(errors, [])
  await page.close()
  console.log('ok: real silent playback, mute, pause, fullscreen, one decoder, scrolling, detail, background, text-only')
}
