import { parseFeed } from './adapters'
import type { Library, Platform, Snapshot, Source } from './model'

declare global {
  interface Window {
    ChuanNative?: { postMessage: (data: string) => void; onmessage: (event: MessageEvent<string>) => void }
    chuanBack?: () => boolean
  }
}
const android = import.meta.env.MODE === 'android'
let preview: typeof import('./preview') | undefined
let sequence = 0
const inflight = new Map<number, { resolve: (value: unknown) => void; reject: (error: Error) => void }>()
if (android && window.ChuanNative) {
  window.ChuanNative.onmessage = (event) => {
    const { id, value, error } = JSON.parse(event.data)
    const pending = inflight.get(id)
    if (!pending) return
    inflight.delete(id)
    if (error) pending.reject(new Error(error))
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
  | 'connect'
  | 'forget'
  | 'open'
function call<T>(op: Operation, params = {}) {
  return new Promise<T>((resolve, reject) => {
    const bridge = window.ChuanNative
    if (!bridge) throw new Error('请更新 Android System WebView 后重试')
    const id = ++sequence
    const timer = setTimeout(() => {
      inflight.delete(id)
      reject(new Error('本机操作超时，请重试'))
    }, 90000)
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

let ready: Promise<Snapshot> | undefined
export function init(): Promise<Snapshot> {
  return (ready ??=
    import.meta.env.MODE === 'android'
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
  op: Exclude<Operation, 'notices' | 'init' | 'takeShare' | 'test' | 'load' | 'open'>,
  params = {},
) {
  if (android) await call(op, params)
  else preview!.persist(data)
}
export const takeShare = async () => (android ? call<string>('takeShare') : '')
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
