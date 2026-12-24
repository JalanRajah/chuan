// Local development only. Gradle excludes this entire module from Android builds.
import ig from '../../fixtures/instagram.json'
import x from '../../fixtures/x.json'
import type { Library, Source } from './model'

const storageKey = 'chuan.v1'
const photos = import.meta.glob<string>('../../fixtures/photos/*.webp', {
  query: '?inline',
  import: 'default',
  eager: true,
})
export const photo = (name: string) => photos['../../fixtures/photos/' + name + '.webp']

export function init() {
  const data: Library = JSON.parse(localStorage.getItem(storageKey) ?? 'null') ?? {
    saved: [],
    sources: {},
    demo: true,
    textOnly: false,
  }
  return { ...data, samples: { ig, x } }
}

export function persist({ saved, sources, demo, textOnly }: Library) {
  localStorage.setItem(storageKey, JSON.stringify({ saved, sources, demo, textOnly }))
}

export async function read(source: Source) {
  let response: Response
  try {
    response = await fetch(source.url, {
      headers: { Accept: 'application/json' },
      credentials: 'omit',
      redirect: 'error',
      referrerPolicy: 'no-referrer',
      signal: AbortSignal.timeout(15000),
    })
  } catch {
    throw new Error('请求失败，请检查网络、地址和浏览器跨域权限')
  }
  if (!response.ok) throw new Error('接口返回 HTTP ' + response.status)
  if (!/[/+]json(?:;|$)/i.test(response.headers.get('content-type') ?? ''))
    throw new Error('接口需返回 JSON 格式')
  if (!response.body) throw new Error('接口没有返回内容')
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let content = '',
    length = 0
  while (true) {
    const { done, value } = await reader.read()
    if (done) return content + decoder.decode()
    length += value.byteLength
    if (length > 1024 * 1024) {
      void reader.cancel()
      throw new Error('响应超过 1 MB')
    }
    content += decoder.decode(value, { stream: true })
  }
}
