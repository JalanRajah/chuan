export const platforms = ['ig', 'x'] as const
export type Platform = (typeof platforms)[number]
export const names = { ig: 'Instagram', x: 'X' }
export type Source = { url: string; path: string }
export type Sources = Partial<Record<Platform, Source>>
export type Sessions = Partial<Record<Platform, true>>
export type Post = {
  key: string
  platform: Platform
  name: string
  handle: string
  text: string
  time?: number
  avatar?: string
  media?: string
  video?: string
  page?: number
  sample?: { avatar: string; image?: string }
}
export type Bookmark = {
  key: string
  title: string
  note: string
  tags: string
  savedAt: number
}
export type Library = {
  saved: Bookmark[]
  sources: Sources
  demo: boolean
  textOnly: boolean
}
export type RawSamples = Record<Platform, unknown>
export type Snapshot = Library & {
  samples?: RawSamples
  sessions?: Sessions
  debugDevice?: boolean
  xForYou?: boolean
}
export function platformOf(key: string): Platform {
  return key.startsWith('demo:ig:') || key.startsWith('https://www.instagram.com/') ? 'ig' : 'x'
}
