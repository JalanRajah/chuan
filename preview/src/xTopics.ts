import type { PostId } from './xTimeline.ts'

// Preview fixtures only. X's website owns real account preferences.
export const topicNames = {
  politics: '政治',
  sports: '体育',
  business: '商业和金融',
  technology: '科技',
  entertainment: '娱乐与艺术',
  ai: '人工智能',
  gaming: '游戏竞技',
  crypto: '加密货币',
  video: '视频',
} as const
export type Topic = keyof typeof topicNames
export type Pauses = Partial<Record<Topic, number>>
export const topicIds = Object.keys(topicNames) as Topic[]
export const pauseDuration = 24 * 60 * 60 * 1000

const topics: Record<PostId, Topic> = {
  eruption: 'technology', orbit: 'technology', apollo: 'technology',
  night: 'entertainment', kyoto: 'entertainment', wave: 'sports',
  harbour: 'entertainment', lanterns: 'entertainment', ridge: 'sports',
  council: 'politics', studio: 'business', denoise: 'ai', finals: 'gaming',
  wallet: 'crypto', shortFilm: 'video',
}

export function visibleRecommendations(ids: readonly PostId[], pauses: Pauses, now = Date.now()) {
  return ids.filter(id => (pauses[topics[id]] ?? 0) <= now)
}

export function activePauses(value: unknown, now = Date.now()): Pauses {
  const result: Pauses = {}
  if (!value || typeof value !== 'object') return result
  for (const id of topicIds) {
    const until = (value as Pauses)[id]
    if (typeof until === 'number' && until > now && until <= now + pauseDuration) result[id] = until
  }
  return result
}

export function toggleTopic(current: Pauses, id: Topic, now = Date.now()): Pauses {
  const next = activePauses(current, now)
  if (next[id]) delete next[id]
  else next[id] = now + pauseDuration
  return next
}
