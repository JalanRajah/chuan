import assert from 'node:assert/strict'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { runnerImport } from 'vite'
import { attachDockGestures, dockGesture, isDockTap } from '../src/dock.ts'
import { dy, ig, isXAction, sectionFor, x, xhs } from '../src/platform.ts'
import { sections } from '../src/sectionData.ts'

test('a re-tap opens only the current platform’s ordered actions', () => {
  for (const [site, names] of [
    [ig, ['快拍', 'Reels', '探索']],
    [x, ['为你推荐', '正在关注', '历史', '个人资料', '搜索', '设置']],
    [xhs, ['笔记', '同城', '话题']],
    [dy, ['推荐', '关注', '喜欢', '收藏']],
  ]) {
    assert.deepEqual(site.actions.map(action => action.label), names)
    assert.equal(new Set(site.actions.map(action => action.id)).size, names.length)
  }
})

test('a light touch tolerates small motion, a hold is never a tap', () => {
  const slight = dockGesture('tap', 4, -5)
  assert.equal(isDockTap(slight, 100), true)
  assert.equal(isDockTap(slight, 500), false)
  assert.equal(isDockTap(slight, 1200), false)
})

test('horizontal swipes remain slides after reversing or moving off the row', () => {
  for (const dx of [-120, -8, 8, 120]) {
    const gesture = dockGesture('tap', dx, 2)
    assert.equal(gesture, 'slide')
    assert.equal(dockGesture(gesture, 0, 0), 'slide')
    assert.equal(dockGesture(gesture, 0, -75), 'slide')
    assert.equal(isDockTap(gesture, 50), false)
  }
})

test('up and down swipes cancel the tap even after reversing or turning sideways', () => {
  for (const dy of [-800, -8, 8, 800]) {
    const gesture = dockGesture('tap', 3, dy)
    assert.equal(gesture, 'cancel')
    assert.equal(dockGesture(gesture, 0, 0), 'cancel')
    assert.equal(dockGesture(gesture, 100, 2), 'cancel')
    assert.equal(isDockTap(gesture, 200), false)
  }
})

test('Douyin returns to the existing player and has three distinct account views', () => {
  assert.deepEqual(dy.actions.map(a => a.id), ['recommend', 'following', 'liked', 'favorites'])
  assert.equal(sectionFor(dy.actions[0]), undefined)
  assert.equal('recommend' in sections, false)
  assert.equal(sections.following.layout, 'rows')
  assert.equal(sections.liked.layout, 'tiles')
  assert.equal(sections.favorites.layout, 'tiles')
  assert.notDeepEqual(sections.liked.entries, sections.favorites.entries)
})

test('X website and preview actions never push a second reader header', () => {
  assert.deepEqual(x.actions.map(item => item.id), ['for-you', 'x-following', 'history', 'profile', 'search', 'settings'])
  for (const action of x.actions) {
    assert.equal(isXAction(action), true)
    assert.equal(sectionFor(action), undefined)
  }
  for (const site of [ig, xhs, dy]) assert.ok(!site.actions.some(isXAction))
})

test('each action apart from the home feed opens its own populated local section', () => {
  const ids = [ig, x, xhs, dy].flatMap(site => site.actions.map(sectionFor)).filter(Boolean).map(item => item.id)
  assert.deepEqual(Object.keys(sections).sort(), ids.sort())
  const titles = new Set()
  for (const id of ids) {
    const page = sections[id]
    if (['stories', 'explore', 'video'].includes(page.layout)) continue
    assert.ok(page.entries.length > 0)
    assert.ok(!titles.has(page.lead[1]))
    titles.add(page.lead[1])
  }
})

function touchDock(t, { active = 0, count = 4, lens, reduced = false, width = 52 } = {}) {
  const events = []
  const host = new EventTarget()
  const left = 57
  host.dataset = {}
  host.style = {
    setProperty(name, value) { this[name] = value },
    removeProperty(name) { delete this[name] },
  }
  host.parentElement = { getBoundingClientRect: () => ({ left }) }
  const tabs = Array.from({ length: count }, (_, i) => ({
    dataset: {}, offsetLeft: 3 + width * i, offsetWidth: width,
    matches: selector => i === active && selector.includes('aria-selected'),
    setPointerCapture() {},
    click() {
      events.push(i === active ? 'menu' : i)
      active = i
    },
  }))
  host.querySelectorAll = () => tabs
  host.closest = () => null
  globalThis.window = Object.assign(new EventTarget(), { matchMedia: () => ({ matches: reduced }) })
  globalThis.document = new EventTarget()
  const detach = attachDockGestures(host, () => {}, lens)
  t.after(() => {
    detach()
    delete globalThis.window
    delete globalThis.document
  })
  const send = (type, x = 0, dy = 0, time = 0) => {
    const event = new Event(type, { cancelable: true })
    Object.defineProperty(event, 'timeStamp', { value: time })
    return host.dispatchEvent(Object.assign(event, {
      pointerType: 'touch', pointerId: 1, isPrimary: true, button: 0,
      clientX: left + 3 + (x + .5) * width, clientY: 740 + dy,
    }))
  }
  return { host, tabs, send, events, detach }
}

test('CSS highlight follows the finger, then only the release target activates', t => {
  const { host, send, events, tabs } = touchDock(t)
  send('pointerdown')
  send('pointermove', 1.25, -3, 50)
  assert.equal(host.style['--dock-lens-left'], '68px')
  assert.equal(tabs[1].dataset.dockTarget, '')
  send('pointermove', 2.2, 15, 130)
  assert.equal(tabs[1].dataset.dockTarget, undefined)
  assert.equal(tabs[2].dataset.dockTarget, '')
  assert.deepEqual(events, [])
  send('pointerup', 3, 0, 270)
  assert.deepEqual(events, [3])
  assert.equal(host.dataset.dockSliding, undefined)
  assert.equal(host.style['--dock-lens-left'], undefined)
  assert.ok(tabs.every(s => s.dataset.dockTarget === undefined))
  send('pointerdown', 3)
  send('pointermove', 2)
  send('pointerup', 0)
  assert.deepEqual(events, [3, 0])
})

test('quick swipes without a move event, both ends and custom slot widths', t => {
  const { send, events, host } = touchDock(t, { count: 3, width: 38 })
  send('pointerdown', 0)
  send('pointerup', 1)
  send('pointerdown', 1)
  send('pointermove', 20)
  assert.equal(host.style['--dock-lens-left'], '79px')
  send('pointerup', 20)
  send('pointerdown', 2)
  send('pointermove', -30)
  assert.equal(host.style['--dock-lens-left'], '3px')
  send('pointerup', -30)
  assert.deepEqual(events, [1, 2, 0])
})

test('sliding back onto the active tab does not open actions, but the next tap does', t => {
  const { host, send, events, detach } = touchDock(t)
  send('pointerdown')
  send('pointermove', 3)
  send('pointerup', 0)
  send('pointerdown')
  send('pointerup', 0, 0, 660)
  assert.deepEqual(events, [])
  send('pointerdown')
  send('pointerup', .04, 2, 70)
  assert.deepEqual(events, ['menu'])
  assert.equal(host.dispatchEvent(new Event('touchend', { cancelable: true })), false)
  detach()
  assert.equal(host.dispatchEvent(new Event('touchend', { cancelable: true })), true)
})

test('vertical motion never moves the bar or switches tabs, even after turning', t => {
  const { host, send, events } = touchDock(t)
  for (const distance of [-160, 30]) {
    send('pointerdown')
    assert.equal(send('pointermove', 0, distance), false)
    send('pointermove', 2, 0)
    send('pointerup', 2)
    send('pointerdown')
    send('pointerup', 0, distance)
    assert.equal(host.style.top, undefined)
    assert.equal(host.style.bottom, undefined)
    assert.equal(host.dataset.dockSliding, undefined)
  }
  assert.deepEqual(events, [])
  send('pointerdown', 1)
  send('pointerup', 1, 2)
  assert.deepEqual(events, [1])
})

test('cancellation, lost capture, rotation, blur and a second finger leave no hover or selection', t => {
  const { host, send, events } = touchDock(t)
  for (const type of ['pointercancel', 'lostpointercapture', 'resize', 'blur', 'pointerdown', 'visibilitychange']) {
    send('pointerdown')
    send('pointermove', 1)
    if (type === 'pointercancel' || type === 'lostpointercapture') send(type, 1)
    else if (type === 'visibilitychange') document.dispatchEvent(new Event(type))
    else window.dispatchEvent(Object.assign(new Event(type), { pointerId: 2 }))
    send('pointerup', 2)
    assert.equal(host.dataset.dockSliding, undefined)
    assert.deepEqual(events, [])
  }
})

test('a single shortcut never opens its menu through a swipe', t => {
  const { send, events } = touchDock(t, { count: 1 })
  send('pointerdown')
  send('pointermove', -2)
  send('pointerup', -2)
  assert.deepEqual(events, [])
})

test('reduced motion indicates the nearest whole slot and still waits for release', t => {
  const { send, host, events } = touchDock(t, { reduced: true })
  send('pointerdown')
  send('pointermove', 1.25)
  assert.equal(host.style['--dock-lens-left'], '55px')
  assert.deepEqual(events, [])
  send('pointerup', 1.25)
  assert.deepEqual(events, [1])
})

test('liquid mode hands the same release target to its lens and to the tab, exactly once', t => {
  const calls = []
  const lens = {
    press(index) { calls.push(['press', index]); return true },
    move(x) { calls.push(['move', x]) },
    release(index) { calls.push(['release', index]) },
  }
  const { host, send, events } = touchDock(t, { lens, active: 3 })
  send('pointerdown', 3)
  send('pointermove', 2, -6)
  assert.deepEqual(events, [])
  assert.equal(host.dataset.dockSliding, undefined)
  send('pointerup', 1)
  send('lostpointercapture', 1)
  assert.deepEqual(calls, [['press', 3], ['move', 133], ['release', 1]])
  assert.deepEqual(events, [1])
  send('pointerdown', 1)
  send('pointermove', 2)
  send('pointercancel', 2)
  assert.deepEqual(calls.at(-1), ['release', null])
  assert.deepEqual(events, [1])
})

test('liquid lens moves across three icons while the dock stays centred', async () => {
  const entry = fileURLToPath(new URL('../src/lib/glass-tab-bar-motion.ts', import.meta.url))
  const { module: { createTabBarMotion } } = await runnerImport(entry, { configFile: false })
  const slots = [29, 81, 133, 185].map(x => ({ x, w: 52, off: false }))
  const motion = createTabBarMotion({ w: 214, h: 48, slots }, 0)
  assert.ok(motion.press({ x: 29, y: 24 }))
  for (let step = 0; step <= 30; step++) {
    motion.move({ x: 29 + 8 * step, y: 24 }, false)
    const { bar, lens } = motion.step(1 / 60)
    assert.equal(bar.x, 0)
    assert.equal(bar.y, 0)
    assert.equal(motion.selected, 0)
    if (step === 16) assert.ok(lens.x > slots[1].x && lens.x < slots[3].x)
  }
  assert.equal(motion.release(true), 3)
  for (let i = 0; i < 100; i++) motion.step(1 / 60)
  const end = motion.step(1 / 60)
  assert.equal(end.moving, false)
  assert.equal(end.lens.x, slots[3].x)
})
