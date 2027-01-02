// Each site owns its search capability. The shared control has no list of URL patterns.
export interface SiteSearch {
  readonly value: string
  readonly label: string
  readonly search?: { readonly origin: string; toURL: (text: string) => string }
}

// Each site supplies content actions. The toolbar always appends the shared account switcher.
interface PreviewSite extends SiteSearch {
  readonly loginUrl: `https://${string}`
  readonly actions: readonly { readonly id: string; readonly label: string }[]
}

export const ig = {
  value: 'ig',
  label: 'Instagram',
  loginUrl: 'https://www.instagram.com/accounts/login/',
  actions: [
    { id: 'stories', label: '快拍' },
    { id: 'reels', label: 'Reels' },
    { id: 'explore', label: '探索' },
  ],
  search: {
    origin: 'https://www.instagram.com',
    toURL: (text: string) => '/explore/search/keyword/?q=' + encodeURIComponent(text),
  },
} as const satisfies PreviewSite
export const x = {
  value: 'x',
  label: 'X',
  loginUrl: 'https://x.com/i/flow/login',
  actions: [
    { id: 'for-you', label: '为你推荐' },
    { id: 'x-following', label: '正在关注' },
    { id: 'history', label: '历史' },
    { id: 'profile', label: '个人资料' },
    { id: 'search', label: '搜索' },
    { id: 'settings', label: '设置' },
  ],
  search: {
    origin: 'https://x.com',
    toURL: (text: string) => '/search?q=' + encodeURIComponent(text) + '&src=typed_query',
  },
} as const satisfies PreviewSite
export const xhs = {
  value: 'xhs',
  label: '小红书',
  loginUrl: 'https://www.xiaohongshu.com/website-login/login',
  actions: [
    { id: 'notes', label: '笔记' },
    { id: 'nearby', label: '同城' },
    { id: 'topics', label: '话题' },
  ],
  search: {
    origin: 'https://www.xiaohongshu.com',
    toURL: (text: string) =>
      '/search_result?keyword=' + encodeURIComponent(text) + '&source=web_explore_feed',
  },
} as const satisfies PreviewSite
export const dy = {
  value: 'dy',
  label: '抖音',
  // Douyin shows its own sign-in prompt for signed-out visitors to their personal page.
  loginUrl: 'https://www.douyin.com/user/self',
  actions: [
    { id: 'recommend', label: '推荐' },
    { id: 'following', label: '关注' },
    { id: 'liked', label: '喜欢' },
    { id: 'favorites', label: '收藏' },
  ],
  search: {
    origin: 'https://www.douyin.com',
    toURL: (text: string) => {
      if (/^\.{1,2}$/.test(text)) return ''
      return '/search/' + encodeURIComponent(text) + '?type=general'
    },
  },
} as const satisfies PreviewSite

export type ActionSite = typeof ig | typeof x | typeof xhs | typeof dy
export type PlatformAction = ActionSite['actions'][number]
export type XAction = typeof x.actions[number]
export function isXAction(action: PlatformAction): action is XAction {
  return x.actions.some(item => item.id === action.id)
}
// X uses its own tabs. Other previews can push a section over the existing player.
export type SectionAction = Exclude<PlatformAction, XAction | { id: 'recommend' }>

export function sectionFor(action?: PlatformAction): SectionAction | undefined {
  return !action || action.id === 'recommend' || isXAction(action) ? undefined : action
}

// Android handles a fixed local action instead of loading a remote document into the
// offline WebView. Only a platform ID crosses that boundary, never an account or a URL.
export function loginLink(site: ActionSite, androidPreview: boolean) {
  return {
    href: androidPreview ? 'https://appassets.androidplatform.net/sign-in/' + site.value : site.loginUrl,
    target: androidPreview ? '_self' : '_blank',
    rel: 'noopener noreferrer',
    referrerPolicy: 'no-referrer',
  } as const
}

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
