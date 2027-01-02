// Local X fixtures. Only the IDs of posts actually displayed in this tab enter history.
export const timelines = {
  'for-you': ['eruption', 'orbit', 'apollo', 'night', 'kyoto', 'wave',
    'council', 'studio', 'denoise', 'finals', 'wallet', 'shortFilm'],
  following: ['harbour', 'lanterns', 'ridge', 'apollo'],
} as const
export type PostId = (typeof timelines)[keyof typeof timelines][number]
export type XView = keyof typeof timelines | 'history' | 'profile'
export type Visit = { id: PostId; time: number }

export function createReadingHistory() {
  const accounts = new Map<string, Visit[]>()
  return {
    read(handle: string): readonly Visit[] {
      return accounts.get(handle) ?? []
    },
    record(handle: string, id: PostId, time: number) {
      const previous = accounts.get(handle) ?? []
      accounts.set(handle, [{ id, time }, ...previous.filter(item => item.id !== id)])
    },
  }
}
