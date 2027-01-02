import { timelines, type PostId } from './xTimeline.ts'

export const authors = {
  launch: ['星际视野', '@orbit_lab'],
  night: ['在轨日记', '@orbit_note'],
  day: ['光影档案', '@frame_log'],
  film: ['散步相机', '@slow_lens'],
  walker: ['街角档案', '@after_ten'],
} as const
export type Author = keyof typeof authors
export const byline: Record<PostId, Author> = {
  eruption: 'launch', orbit: 'night', apollo: 'day', night: 'film', kyoto: 'walker',
  wave: 'night', harbour: 'walker', lanterns: 'film', ridge: 'day',
  council: 'walker', studio: 'day', denoise: 'film', finals: 'night', wallet: 'launch', shortFilm: 'film',
}

// Each demo account has one post of its own, in addition to the shared timeline.
export type ItemId = PostId | 'profile'
const stats: Record<ItemId, [replies: number, reposts: number, likes: number, views: number]> = {
  eruption: [1234, 1405, 20000, 185700],
  orbit: [24, 86, 637, 15832],
  apollo: [18, 43, 312, 8671],
  night: [7, 21, 168, 3246],
  kyoto: [12, 58, 561, 12422],
  wave: [29, 67, 813, 25763],
  harbour: [6, 15, 125, 2496],
  lanterns: [12, 28, 354, 5852],
  ridge: [9, 31, 289, 6256],
  council: [8, 14, 109, 2374],
  studio: [21, 27, 246, 8105],
  denoise: [22, 41, 563, 13580],
  finals: [39, 107, 1830, 52328],
  wallet: [19, 26, 164, 3987],
  shortFilm: [18, 73, 401, 9425],
  profile: [5, 12, 93, 1872],
}

export type Reaction = {
  liked: boolean
  bookmarked: boolean
  reposted: boolean
  replies: readonly string[]
  quotes: readonly string[]
}
type Activity = {
  items: Partial<Record<ItemId, Reaction>>
  following: ReadonlySet<Author>
}
type Event =
  | { kind: 'liked' | 'bookmarked' | 'reposted'; id: ItemId }
  | { kind: 'reply' | 'quote'; id: ItemId; text: string }
  | { kind: 'follow'; author: Author }

const initialFollowing = new Set(timelines.following.map(id => byline[id]))
const initial: Activity = { items: {}, following: initialFollowing }
const empty: Reaction = { liked: false, bookmarked: false, reposted: false, replies: [], quotes: [] }

export function reactionFor(state: Activity, id: ItemId) {
  return state.items[id] ?? empty
}

export function postCounts(id: ItemId, reaction: Reaction) {
  const [replies, reposts, likes, views] = stats[id]
  return {
    replies: replies + reaction.replies.length,
    reposts: reposts + Number(reaction.reposted) + reaction.quotes.length,
    likes: likes + Number(reaction.liked),
    views,
  }
}

export function formatCount(value: number) {
  return value >= 10_000 ? Number((value / 10_000).toFixed(1)) + '万' : value.toLocaleString('zh-CN')
}

export function followingDelta(state: Activity) {
  return state.following.size - initialFollowing.size
}

export function followedPosts(state: Activity) {
  const added = timelines['for-you'].filter(id => !initialFollowing.has(byline[id]))
  return [...added, ...timelines.following].filter(id => state.following.has(byline[id]))
}

export const textLimit = 280
function apply(state: Activity, event: Event): Activity {
  if (event.kind === 'follow') {
    const following = new Set(state.following)
    if (following.has(event.author)) following.delete(event.author)
    else following.add(event.author)
    return { ...state, following }
  }
  const current = reactionFor(state, event.id)
  const next = { ...current }
  if ('text' in event) {
    const value = event.text.trim()
    if (!value || Array.from(value).length > textLimit) return state
    const key = event.kind === 'reply' ? 'replies' : 'quotes'
    next[key] = [value, ...current[key]]
  } else {
    next[event.kind] = !current[event.kind]
  }
  return { ...state, items: { ...state.items, [event.id]: next } }
}

// Shared by the mounted home, history, following and profile views. Nothing is sent or persisted.
export function createXActivity() {
  const records = new Map<string, Activity>()
  const listeners = new Set<() => void>()
  const read = (handle: string) => records.get(handle) ?? initial
  return {
    read,
    subscribe(listener: () => void) {
      listeners.add(listener)
      return () => { listeners.delete(listener) }
    },
    update(handle: string, event: Event) {
      const before = read(handle)
      const after = apply(before, event)
      if (after === before) return
      records.set(handle, after)
      for (const notify of listeners) notify()
    },
  }
}

// Shared links never contain the sender's name, settings, account selection or typed text.
export function postLink(page: string, id: PostId) {
  const url = new URL(page)
  url.search = ''
  url.searchParams.set('post', id)
  url.hash = 'x'
  return url.href
}

export function recommendations(query: string): readonly PostId[] {
  const id = new URLSearchParams(query).get('post')
  if (!id || !Object.hasOwn(byline, id)) return timelines['for-you']
  return [id as PostId, ...timelines['for-you'].filter(item => item !== id)]
}
