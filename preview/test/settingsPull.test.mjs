import assert from 'node:assert/strict'
import { test } from 'node:test'
import { attachSettingsPull } from '../src/settingsPull.ts'

function settingsSheet(t, size = 780) {
  let dismissals = 0
  const attrs = new Set()
  const values = new Map()
  const layer = Object.assign(new EventTarget(), {
    querySelector: selector => selector === '.settings-sheet' ? layer : null,
    offsetHeight: size,
    closest: () => null,
    setPointerCapture() {},
    setAttribute: name => attrs.add(name),
    removeAttribute: name => attrs.delete(name),
    style: {
      setProperty: (name, value) => values.set(name, Number(value)),
      removeProperty: name => values.delete(name),
    },
  })
  const detach = attachSettingsPull(layer, () => dismissals++)
  t.after(detach)
  function send(type, x, y, time, extra = {}) {
    const event = new Event(type, { cancelable: true })
    Object.assign(event, {
      pointerId: 1, button: 0, isPrimary: true, clientX: x, clientY: y, detail: 1, ...extra,
    })
    Object.defineProperty(event, 'timeStamp', { value: time })
    return layer.dispatchEvent(event)
  }
  return {
    send, detach, layer,
    get closed() { return dismissals },
    get progress() { return values.get('--sheet-pull') },
    get dragging() { return attrs.has('data-pulling') },
  }
}

test('settings follow a downward pull, clamp to the sheet height, and dismiss only once', t => {
  const view = settingsSheet(t, 760)
  view.send('pointerdown', 102, 72, 0)
  view.send('pointermove', 108, 262, 400)
  assert.equal(view.dragging, true)
  assert.equal(view.progress, 0.25)
  view.send('pointermove', 102, 900, 1100)
  assert.equal(view.progress, 1)
  assert.equal(view.closed, 0)
  view.send('pointerup', 102, 875, 1200)
  view.send('lostpointercapture', 102, 875, 1210)
  assert.equal(view.closed, 1)
  assert.equal(view.progress, undefined)
  assert.equal(view.dragging, false)
})

test('settings dismissal adapts to short screens and quick flicks', t => {
  for (const [height, distance, ms, expected] of [
    [780, 36, 50, 1], [780, 36, 190, 0], [780, 35, 32, 0],
    [250, 55, 600, 1], [250, 54, 600, 0], [780, 128, 700, 1], [780, 127, 700, 0],
  ]) {
    const view = settingsSheet(t, height)
    view.send('pointerdown', 162, 87, 0)
    view.send('pointerup', 164, 87 + distance, ms)
    assert.equal(view.closed, expected, `height=${height} distance=${distance} ms=${ms}`)
  }
})

test('reversing, cancelling or swiping sideways on settings never opens the row underneath', t => {
  const view = settingsSheet(t, 780)
  for (const [x, y, end, type] of [
    [80, 155, 400, 'pointerup'], [200, 70, 400, 'pointerup'], [200, 330, 148, 'pointerup'],
    [200, 350, 390, 'pointercancel'], [200, 350, 390, 'lostpointercapture'],
  ]) {
    view.send('pointerdown', 200, 150, 0)
    view.send('pointermove', x, y, 200)
    view.send(type, x, end, 375)
    assert.equal(view.progress, undefined)
    assert.equal(view.dragging, false)
    assert.equal(view.closed, 0)
    assert.equal(view.send('click'), false)
    assert.equal(view.send('click', 0, 0, 390, { detail: 0 }), true)
  }
  view.send('pointerdown', 102, 150, 510)
  view.send('pointerup', 101, 151, 590)
  assert.equal(view.send('click'), true)
})

test('a claimed shortcut can travel down off the bar without dismissing the settings sheet', t => {
  const view = settingsSheet(t, 720)
  view.send('pointerdown', 116, 166, 0)
  view.send('dockhold', 116, 166, 420)
  view.send('pointermove', 116, 385, 510)
  view.send('pointerup', 116, 405, 600)
  assert.equal(view.closed, 0)
  assert.equal(view.dragging, false)
  assert.equal(view.send('click', 116, 405, 608), false)
  view.send('pointerdown', 130, 120, 690)
  view.send('pointerup', 130, 400, 950)
  assert.equal(view.closed, 1)
})

test('scrolling platform search results never starts a settings pull', t => {
  const view = settingsSheet(t, 650)
  view.layer.closest = selector => selector.includes('.platform-search') ? view.layer : null
  view.send('pointerdown', 125, 210, 0)
  view.send('pointermove', 124, 365, 120)
  assert.equal(view.dragging, false)
  view.send('pointerup', 124, 442, 200)
  assert.equal(view.closed, 0)
  assert.equal(view.progress, undefined)
})

test('account and catalogue scrolling never dismisses the settings sheet', t => {
  for (const name of ['.platform-accounts', '.platform-accounts-layer', '.platform-catalog']) {
    const view = settingsSheet(t, 740)
    view.layer.closest = selector => selector.split(', ').includes(name)
      ? { scrollTop: name === '.platform-catalog' ? 38 : 0 } : null
    view.send('pointerdown', 175, 280, 0)
    view.send('pointermove', 175, 512, 380)
    assert.equal(view.dragging, false)
    view.send('pointerup', 175, 540, 410)
    assert.equal(view.closed, 0)
  }
})

test('closing settings while pulling removes gesture state and handlers', t => {
  const view = settingsSheet(t)
  view.send('pointerdown', 180, 92, 0)
  view.send('pointermove', 180, 240, 145)
  assert.equal(view.dragging, true)
  view.detach()
  view.send('pointerup', 180, 260, 190)
  assert.equal(view.progress, undefined)
  assert.equal(view.dragging, false)
  assert.equal(view.closed, 0)
})

test('a second finger cancels the pull and cannot dismiss settings', t => {
  const view = settingsSheet(t)
  view.send('pointerdown', 173, 100, 0)
  view.send('pointermove', 173, 260, 100)
  view.send('pointerdown', 85, 240, 110, { pointerId: 2, isPrimary: false })
  view.send('pointerup', 173, 310, 180)
  view.send('pointerup', 85, 350, 190, { pointerId: 2, isPrimary: false })
  assert.equal(view.dragging, false)
  assert.equal(view.closed, 0)
  assert.equal(view.send('click'), false)
})
