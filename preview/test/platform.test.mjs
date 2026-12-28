import assert from 'node:assert/strict'
import { test } from 'node:test'
import { dy, ig, resolveSearch, x, xhs } from '../src/platform.ts'

for (const [site, origin, path, key] of [
  [ig, 'https://www.instagram.com', '/explore/search/keyword/', 'q'],
  [x, 'https://x.com', '/search', 'q'],
  [xhs, 'https://www.xiaohongshu.com', '/search_result', 'keyword'],
  [dy, 'https://www.douyin.com', '/search/', null],
]) {
  test(site.label + ' keeps the full query on the selected site', () => {
    assert.equal(resolveSearch(site, '   '), null)
    for (const term of ['海边 🌊', ' C++ & #晚风 / ?x=1 ', 'https://elsewhere.example/', '%2e%2e']) {
      const url = resolveSearch(site, term)
      assert.equal(url.origin, origin)
      assert.equal(url.hash, '')
      if (key) {
        assert.equal(url.pathname, path)
        assert.equal(url.searchParams.get(key), term.trim())
      } else {
        assert.equal(url.pathname, path + encodeURIComponent(term.trim()))
      }
    }
  })
}

test('new sites provide their own routes and cannot redirect to another site', () => {
  const site = { value: 'next', label: '新增平台' }
  const origin = 'https://next.example'
  const resolve = (toURL) => resolveSearch({ ...site, search: { origin, toURL } }, '海浪')
  assert.equal(resolveSearch(site, '海浪'), null)
  assert.equal(resolve((query) => '/find?k=' + encodeURIComponent(query)).searchParams.get('k'), '海浪')
  for (const path of ['https://x.com/search', '//x.com/', '/\\x.com/', 'http://next.example/', '']) {
    assert.equal(
      resolve(() => path),
      null,
    )
  }
  for (const path of ['.', '..']) assert.equal(resolveSearch(dy, path), null)
})
