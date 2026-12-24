import type { Platform, Post } from './model.ts'
import { postLink } from './links.ts'

type Obj = Record<string, unknown>
function obj(input: unknown): Obj {
  return input && typeof input === 'object' && !Array.isArray(input) ? (input as Obj) : {}
}
function field(input: unknown, limit = 5000): string {
  if (typeof input === 'number' && Number.isSafeInteger(input)) return String(input)
  return typeof input === 'string' ? input.trim().slice(0, limit) : ''
}
function date(input: unknown): number | undefined {
  const stamp = field(input, 50)
  const time = /^\d{10,13}$/.test(stamp)
    ? Number(stamp) * (stamp.length === 10 ? 1000 : 1)
    : Date.parse(stamp)
  return Number.isFinite(time) && time > 0 && time < 8640000000000000 ? time : undefined
}

type Draft = Omit<Post, 'platform' | 'key'> & { id: string; url: string }
type Adapter = {
  list: string
  mapper: (root: Obj) => (item: Obj) => Draft
}

// These field names define our example contracts, not verified platform APIs.
const instagram: Adapter = {
  list: 'items',
  mapper: () => (item) => {
    const user = obj(item.user)
    const code = field(item.code)
    return {
      id: field(item.pk ?? item.id ?? code, 80),
      name: field(user.full_name, 80),
      handle: field(user.username, 60),
      text: field(obj(item.caption).text ?? item.text ?? item.caption),
      time: date(item.taken_at ?? item.created_at),
      url:
        field(item.permalink ?? item.url) ||
        (/^[\w-]{1,80}$/.test(code) ? 'https://www.instagram.com/p/' + code + '/' : ''),
    }
  },
}
const x: Adapter = {
  list: 'data',
  mapper: (root) => {
    const authors = new Map<string, Obj>()
    const users = obj(root.includes).users
    if (Array.isArray(users))
      for (const entry of users) {
        const author = obj(entry)
        if (field(author.id)) authors.set(field(author.id), author)
      }
    return (item) => {
      const user = authors.get(field(item.author_id)) ?? obj(item.user)
      const id = field(item.id ?? item.id_str, 80)
      const handle = field(user.username ?? user.screen_name, 60)
      return {
        id,
        handle,
        name: field(user.name, 80),
        text: field(item.text ?? item.full_text),
        time: date(item.created_at),
        url:
          field(item.url) ||
          (/^\d{1,24}$/.test(id)
            ? 'https://x.com/' + (/^\w{1,15}$/.test(handle) ? handle : 'i/web') + '/status/' + id
            : ''),
      }
    }
  },
}
export const adapters: Record<Platform, Adapter> = { ig: instagram, x }

// Normalized post links end with a stable X status ID or Instagram shortcode.
// Keep the first link for bookmarks even if the platform later changes its path.
export function mergeTimeline(previous: Post[], incoming: Post[], page = 0) {
  const identity = (post: Post) => post.platform + '/' + post.key.split('/').filter(Boolean).at(-1)
  const additions = new Map<string, Post>()
  for (const post of incoming) {
    const key = identity(post)
    if (!additions.has(key)) additions.set(key, post)
  }
  let retained = previous
  for (let index = 0; index < previous.length && additions.size; index++) {
    const key = identity(previous[index])
    const post = additions.get(key)
    if (!post) continue
    additions.delete(key)
    if (!page && post.video && post.video !== previous[index].video) {
      // Instagram can return a playable clip after its poster or renew a signed URL.
      // Keep the original bookmark key and page, and avoid restarting unchanged clips.
      if (retained === previous) retained = previous.slice()
      retained[index] = { ...retained[index], video: post.video, media: post.media ?? retained[index].media }
    }
  }
  if (!additions.size) return retained
  const fresh = [...additions.values()]
  return page ? [...retained, ...fresh.map((post) => ({ ...post, page }))] : [...fresh, ...retained]
}

export function parseFeed(platform: Platform, input: unknown, path = '', demo = false): Post[] {
  let root = input
  if (path)
    for (const part of path.split('.')) {
      if (!root || typeof root !== 'object' || !Object.hasOwn(root, part))
        throw new Error('找不到指定的 JSON 路径')
      root = (root as Obj)[part]
    }
  const adapter = adapters[platform]
  const rows = Array.isArray(root) ? root : obj(root)[adapter.list]
  if (!Array.isArray(rows)) throw new Error('未找到 ' + adapter.list + ' 数组，请检查数据格式和路径')
  const convert = adapter.mapper(obj(root))
  const result = new Map<string, Post>()
  for (const entry of rows.slice(0, 100)) {
    const item = obj(entry)
    const { id, url, name, handle, text, time } = convert(item)
    const link = postLink(url)
    if (!link || !text || (platform === 'ig') !== link.startsWith('https://www.instagram.com/')) continue
    const key = demo ? 'demo:' + platform + ':' + id : link
    const assets = obj(item._sample)
    const sample = demo
      ? { avatar: field(assets.avatar), image: field(assets.image) || undefined }
      : undefined
    result.set(key, {
      platform,
      key,
      name: name || handle || (platform === 'ig' ? 'Instagram' : 'X'),
      handle,
      text,
      time,
      sample,
    })
  }
  if (rows.length && !result.size) throw new Error('未识别到有效的正文和原文链接，请对照样例检查字段')
  return [...result.values()]
}
