import { parseFeed } from './adapters'
import type { Library, Platform, Snapshot, Source } from './model'

declare global {
  interface Window {
    ChuanNative?: { postMessage: (data: string) => void; onmessage: (event: MessageEvent<string>) => void }
    chuanBack?: () => boolean
  }
}
export const android = import.meta.env.MODE === 'android' || import.meta.env.MODE === 'browser-apk'
export class PlatformPrompt extends Error {
  readonly page: string
  constructor(message: string, page: string) {
    super(message)
    this.page = page
  }
}
let preview: typeof import('./preview') | undefined
let sequence = 0
const inflight = new Map<number, { resolve: (value: unknown) => void; reject: (error: Error) => void }>()
if (android && window.ChuanNative) {
  window.ChuanNative.onmessage = (event) => {
    const { id, value, error, prompt } = JSON.parse(event.data)
    const pending = inflight.get(id)
    if (!pending) return
    inflight.delete(id)
    if (error) pending.reject(prompt ? new PlatformPrompt(error, prompt) : new Error(error))
    else pending.resolve(value)
  }
}

type Operation =
  | 'notices'
  | 'init'
  | 'takeShare'
  | 'put'
  | 'remove'
  | 'prefs'
  | 'clearBookmarks'
  | 'test'
  | 'load'
  | 'login'
  | 'review'
  | 'logout'
  | 'timeline'
  | 'connect'
  | 'forget'
  | 'open'
  | 'browser'
function call<T>(op: Operation, params = {}) {
  return new Promise<T>((resolve, reject) => {
    const bridge = window.ChuanNative
    if (!bridge) throw new Error('请更新 Android System WebView 后重试')
    const id = ++sequence
    const timer = setTimeout(
      () => {
        inflight.delete(id)
        reject(new Error('本机操作超时，请重试'))
      },
      op === 'login' || op === 'review' ? 11 * 60_000 : 90_000,
    )
    inflight.set(id, {
      resolve(value) {
        clearTimeout(timer)
        resolve(value as T)
      },
      reject(error) {
        clearTimeout(timer)
        reject(error)
      },
    })
    bridge.postMessage(JSON.stringify({ version: 1, id, op, ...params }))
  })
}

const browserPreview = import.meta.env.MODE === 'browser'
const previewKey = 'chuan.browser.v1'
let ready: Promise<Snapshot> | undefined
export function init(): Promise<Snapshot> {
  if (browserPreview) {
    return (ready ??= Promise.resolve().then(() => ({
      saved: JSON.parse(localStorage.getItem(previewKey) ?? '[]'),
      demo: false,
      textOnly: false,
      sources: {},
    })))
  }
  return (ready ??= android
    ? call<Snapshot>('init')
    : import('./preview').then((module) => {
        preview = module
        return module.init()
      }))
}
export function photo(name: string) {
  if (!/^[a-z]+$/.test(name)) return
  return android ? '../photos/' + name + '.webp' : preview?.photo(name)
}
export async function saveLibrary(
  data: Library,
  op: 'put' | 'remove' | 'clearBookmarks' | 'prefs' | 'connect' | 'forget',
  params = {},
) {
  if (android) await call(op, params)
  else if (browserPreview) localStorage.setItem(previewKey, JSON.stringify(data.saved))
  else preview!.persist(data)
}
export const takeShare = async () => (android ? call<string>('takeShare') : '')
export function changeSession(platform: Platform, login: boolean) {
  if (!android) throw new Error('请在 Android 版 Chuan 中登录')
  return call<boolean>(login ? 'login' : 'logout', { platform })
}
export const reviewSession = (platform: Platform, prompt?: string) =>
  call<boolean>('review', { platform, prompt })
function localImage(key?: string) {
  return key && /^[a-f0-9-]{36}$/.test(key) ? '/following-media/' + key : undefined
}
export async function readTimeline(
  platform: Platform,
  forYou: boolean,
  page: { after?: string; retain?: string },
) {
  type Row = { url: string; media?: string; video?: string; user?: { avatar?: string } }
  const { posts: rows, cursor } = await call<{ posts: Row[]; cursor: string }>('timeline', {
    platform,
    forYou,
    ...page,
  })
  const images = new Map(rows.map((row) => [row.url, row]))
  const posts = parseFeed(platform, rows).map((post) => {
    const row = images.get(post.key)
    post.avatar = localImage(row?.user?.avatar)
    post.media = localImage(row?.media)
    if (row?.video && /^[a-f0-9-]{36}\/index\.(m3u8|mp4)$/.test(row.video))
      post.video = '/following-video/' + row.video
    return post
  })
  return { posts, cursor }
}
export async function openLink(key: string) {
  if (android) await call('open', { key })
  else window.open(key, '_blank', 'noopener,noreferrer')
}
export async function readSource(platform: Platform, source: Source, test = false) {
  const raw = android
    ? await call<string>(test ? 'test' : 'load', { platform, source })
    : await preview!.read(source)
  let input: unknown
  try {
    input = JSON.parse(raw)
  } catch {
    throw new Error('返回的内容不是有效 JSON')
  }
  return parseFeed(platform, input, source.path)
}

export async function readNotices() {
  if (android) return call<string>('notices')
  const embedded = document.getElementById('licenses')?.textContent
  if (embedded) return embedded
  const files = await Promise.all(
    ['liquid-glass-license.txt', 'dependencies.md'].map(async (file) => {
      const result = await fetch('./' + file)
      return result.ok && !result.headers.get('content-type')?.includes('text/html') ? result.text() : ''
    }),
  )
  return files.join('\n\n')
}

type BrowserCommand =
  | { action: 'show'; platform: Platform; top: number; bottom: number; overlay: boolean; post?: string }
  | { action: 'home' | 'reload' | 'back' | 'forward' | 'reset'; platform: Platform }
export const browserCommand = (params: BrowserCommand) => call<boolean>('browser', params)
