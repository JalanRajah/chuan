// Each site owns its search capability. The shared control has no list of URL patterns.
export interface SiteSearch {
  readonly value: string
  readonly label: string
  readonly search?: { readonly origin: string; toURL: (text: string) => string }
}
export const ig = {
  value: 'ig',
  label: 'Instagram',
  search: {
    origin: 'https://www.instagram.com',
    toURL: (text: string) => '/explore/search/keyword/?q=' + encodeURIComponent(text),
  },
} as const satisfies SiteSearch
export const x = {
  value: 'x',
  label: 'X',
  search: {
    origin: 'https://x.com',
    toURL: (text: string) => '/search?q=' + encodeURIComponent(text) + '&src=typed_query',
  },
} as const satisfies SiteSearch
export const xhs = {
  value: 'xhs',
  label: '小红书',
  search: {
    origin: 'https://www.xiaohongshu.com',
    toURL: (text: string) =>
      '/search_result?keyword=' + encodeURIComponent(text) + '&source=web_explore_feed',
  },
} as const satisfies SiteSearch
export const dy = {
  value: 'dy',
  label: '抖音',
  search: {
    origin: 'https://www.douyin.com',
    toURL: (text: string) => {
      if (/^\.{1,2}$/.test(text)) return ''
      return '/search/' + encodeURIComponent(text) + '?type=general'
    },
  },
} as const satisfies SiteSearch

export function resolveSearch(current: SiteSearch, input: string): URL | null {
  const query = input.trim()
  if (!query || !current.search) return null
  try {
    const path = current.search.toURL(query)
    if (!path.startsWith('/')) return null
    const url = new URL(path, current.search.origin)
    if (url.protocol !== 'https:' || url.username || url.password || url.origin !== current.search.origin)
      return null
    return url
  } catch {
    return null
  }
}
