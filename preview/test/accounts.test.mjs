import { test } from 'node:test'
import assert from 'node:assert/strict'
import { accountPlacement, quickAccountPlacement, activeProfile, demoAccounts, manyAccounts, readAccounts, removeProfile, restoreProfile, saveAccounts, selectAccount, selectProfile } from '../src/previewAccounts.ts'
import { ig, x, xhs, dy, loginLink } from '../src/platform.ts'

test('each platform has one active demo account, independent of the other pickers', () => {
  const book = demoAccounts()
  for (const { value } of [ig, x, xhs, dy]) {
    assert.ok(activeProfile(book[value]))
    assert.equal(book[value].saved.filter(a => a.handle === book[value].active).length, 1)
  }
  const picked = selectProfile(book.x, '@priya')
  assert.equal(activeProfile(picked).name, 'Priya Raman')
  assert.equal(book.x.active, '@nora.wilder')
  assert.equal(book.ig.active, '@slow.tide')
  assert.equal(picked.saved, book.x.saved)
  assert.equal(selectProfile(picked, '@unknown'), picked)
  assert.equal(selectProfile(picked, picked.active), picked)
})

for (const [site, login] of [
  [ig, 'https://www.instagram.com/accounts/login/'],
  [x, 'https://x.com/i/flow/login'],
  [xhs, 'https://www.xiaohongshu.com/website-login/login'],
  [dy, 'https://www.douyin.com/user/self'],
]) {
  test(site.label + ' opens its official website without exposing the opener or preview data', () => {
    const link = loginLink(site, false)
    assert.equal(link.href, login)
    assert.equal(new URL(link.href).origin, site.search.origin)
    assert.equal(link.target, '_blank')
    assert.equal(link.rel, 'noopener noreferrer')
    assert.equal(link.referrerPolicy, 'no-referrer')
  })

  test(site.label + ' uses a local navigation with only the platform ID in Android Preview', () => {
    const link = loginLink(site, true)
    assert.equal(link.href, 'https://appassets.androidplatform.net/sign-in/' + site.value)
    assert.equal(link.target, '_self')
    assert.equal(link.referrerPolicy, 'no-referrer')
  })
}

test('removing another account preserves the active one, removing the last leaves no selection', () => {
  const { x } = demoAccounts()
  assert.equal(removeProfile(x, '@unknown'), x)
  const pair = removeProfile(x, '@adam.marsh')
  assert.equal(pair.active, x.active)
  const one = removeProfile(pair, pair.active)
  assert.equal(activeProfile(one).handle, '@priya')
  const empty = removeProfile(one, one.active)
  assert.deepEqual(empty, { saved: [], active: null })
  assert.equal(activeProfile(empty), undefined)
  assert.equal(selectProfile(empty, '@priya'), empty)
})

test('undo restores the original row order and selection, even for the last account', () => {
  for (const before of Object.values(demoAccounts())) {
    for (const { handle } of before.saved) {
      const after = removeProfile(before, handle)
      const removal = { before, after, handle }
      assert.equal(restoreProfile(after, removal), before)
      assert.equal(restoreProfile(before, removal), before)
      assert.ok(!after.saved.some(profile => profile.handle === handle))
    }
  }
})

test('undo preserves a deliberate switch made after removal', () => {
  const { x: before } = demoAccounts()
  const handle = before.active
  const after = removeProfile(before, handle)
  const removal = { before, after, handle }
  const selected = selectProfile(after, '@priya')
  const returned = selectProfile(selected, after.active)
  for (const current of [selected, returned]) {
    const restored = restoreProfile(current, removal)
    assert.deepEqual(restored.saved, before.saved)
    assert.equal(restored.active, current.active)
    assert.equal(restoreProfile(restored, removal), restored)
  }
})

test('undoing the most recent removal does not bring back a previously removed row', () => {
  const { x } = demoAccounts()
  const before = removeProfile(x, '@priya')
  const after = removeProfile(before, '@adam.marsh')
  const restored = restoreProfile(after, { before, after, handle: '@adam.marsh' })
  assert.deepEqual(restored.saved.map(p => p.handle), ['@nora.wilder', '@adam.marsh'])
})

test('persist valid groups including empty ones and recover corrupted groups independently', t => {
  const original = Object.getOwnPropertyDescriptor(globalThis, 'localStorage')
  t.after(() => {
    if (original) Object.defineProperty(globalThis, 'localStorage', original)
    else delete globalThis.localStorage
  })
  let value = ''
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: {
    getItem: () => value,
    setItem: (_key, data) => { value = data },
  } })
  const book = demoAccounts()
  assert.deepEqual(readAccounts(), book)
  book.x = selectProfile(book.x, '@priya')
  book.xhs = { active: null, saved: [] }
  // Accounts created by the earlier prototype remain readable after the form is removed.
  book.ig = { active: '@sample', saved: [...book.ig.saved, { handle: '@sample', name: '示例' }] }
  assert.equal(saveAccounts(book), true)
  assert.deepEqual(readAccounts(), book)
  for (const group of [
    null, { active: 'missing', saved: [] }, { ...book.x, active: '@absent' },
    { ...book.x, saved: [null] }, { ...book.x, saved: book.x.saved.concat(book.x.saved) },
    { active: 'https://example.com', saved: [{ handle: 'https://example.com', name: 'bad' }] },
    { active: '@a', saved: [{ handle: '@a', name: 'A' }, { handle: '@A', name: 'B' }] },
  ]) {
    value = JSON.stringify({ ...book, x: group })
    assert.deepEqual(readAccounts(), { ...book, x: demoAccounts().x })
  }
  Object.defineProperty(globalThis, 'localStorage', { get() { throw new Error('Storage disabled') } })
  assert.equal(saveAccounts(book), false)
  assert.deepEqual(readAccounts(), demoAccounts())
})

test('account popup stays next to the trigger, choosing above only when needed', () => {
  assert.deepEqual(accountPlacement(676, 419, 467, 178), { side: 'below', top: 473, maxHeight: 195 })
  assert.deepEqual(accountPlacement(676, 561, 609, 124), { side: 'above', top: 431, maxHeight: 547 })
})

test('long lists scroll inside the popup and stay within the editor on short screens', () => {
  assert.deepEqual(accountPlacement(340, 218, 266, 502), { side: 'above', top: 8, maxHeight: 204 })
  assert.deepEqual(accountPlacement(340, 60, 108, 502), { side: 'below', top: 114, maxHeight: 218 })
  assert.deepEqual(accountPlacement(126, 60, 108, 502), { side: 'below', top: 8, maxHeight: 110 })
})

test('the menu and directory select from one book without touching other platforms', () => {
  const initial = demoAccounts()
  let book = initial
  for (const { value } of [ig, x, xhs, dy]) {
    const other = book[value].saved[1].handle
    const next = selectAccount(book, value, other)
    assert.equal(next[value].active, other)
    assert.notEqual(initial[value].active, other)
    assert.equal(selectAccount(next, value, other), next)
    for (const [site, group] of Object.entries(book)) {
      if (site === value) continue
      assert.equal(next[site], group)
      assert.equal(selectAccount(next, site, other), next)
    }
    book = next
  }
})

test('GlassSelect leaves room for its 12px stretch and reverses near the bottom', () => {
  assert.deepEqual(accountPlacement(788, 489, 537, 120, 12), { side: 'below', top: 549, maxHeight: 231 })
  assert.deepEqual(accountPlacement(676, 561, 609, 120, 12), { side: 'above', top: 429, maxHeight: 541 })
  assert.deepEqual(accountPlacement(220, 90, 138, 498, 12), { side: 'below', top: 8, maxHeight: 204 })
})

test('quick switcher always drops below the raised heading and clears the safe edges', () => {
  for (const height of [144, 180, 211, 260, 358, 439, 440, 532, 788, 1050]) {
    const { buttonTop, gap, top, side, maxHeight } = quickAccountPlacement(height, 48)
    assert.equal(side, 'below')
    assert.ok(buttonTop >= 8 && buttonTop <= 72)
    assert.equal(top, buttonTop + 48 + gap)
    assert.ok(maxHeight >= 66)
    assert.ok(top + maxHeight <= height - (height < 440 ? 8 : 80))
  }
})

test('the long-list fixture is isolated and can activate the last account on every site', () => {
  const original = demoAccounts()
  const book = manyAccounts()
  for (const { value } of [ig, x, xhs, dy]) {
    const group = book[value]
    assert.equal(group.saved.length, 14)
    assert.equal(new Set(group.saved.map(p => p.handle)).size, 14)
    assert.equal(group.active, original[value].active)
    const last = group.saved.at(-1).handle
    assert.equal(selectAccount(book, value, last)[value].active, last)
    assert.equal(group.active, original[value].active)
  }
  const handles = Object.values(book).flatMap(group => group.saved.map(p => p.handle))
  assert.equal(new Set(handles).size, handles.length)
  assert.deepEqual(demoAccounts(), original)
})
