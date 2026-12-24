import { useEffect, useMemo, useRef, useState } from 'react'
import { mergeTimeline, parseFeed } from './adapters'
import { names, platforms, type Platform, type Post, type Snapshot, type Source } from './model'
import { PlatformPrompt, readTimeline, readSource } from './runtime'

type Batch = { posts: Post[]; error?: string; prompt?: string; loading?: boolean }
type Refreshable = { refresh: () => Promise<number | undefined> }
type Page = Batch & { cursor: string; appending?: boolean; moreError?: string; morePrompt?: string }
export type Timeline = Page & Refreshable & { loadMore: () => void }
const refreshInterval = 5 * 60_000

// Share one head request across the menu, the timer and repeat taps.
function shareRefresh(read: Refreshable['refresh']) {
  let pending: ReturnType<typeof read> | undefined
  return () => {
    pending ??= read().finally(() => {
      pending = undefined
    })
    return pending
  }
}

// Keep each platform independent. Hide the previous feed immediately when
// changing tabs or accounts, including during slow, out-of-order reads.
function useSessionTimeline(
  platform: Platform,
  sessions: Snapshot['sessions'],
  forYou: boolean,
  home: boolean,
  order: { current: number },
): Timeline | undefined {
  const cache = useRef(new Map<boolean, Page>())
  const owner = useRef(sessions)
  const lastCheck = useRef(0)
  const [result, setResult] = useState<Timeline & { sessions: Snapshot['sessions']; forYou: boolean }>()
  useEffect(() => {
    if (sessions !== owner.current) {
      owner.current = sessions
      cache.current.clear()
    }
    if (!sessions?.[platform]) {
      setResult(undefined)
      return
    }
    let active = true
    let current = cache.current.get(forYou) ?? { posts: [], cursor: '' }
    let paging: Promise<void> | undefined
    function publish(next: Page) {
      if (!active) return
      current = next
      cache.current.set(forYou, next)
      setResult({ sessions, forYou, ...next, loadMore, refresh })
    }
    function loadMore() {
      if (!active || current.loading || current.appending || !current.cursor || document.hidden) return
      paging = append().finally(() => {
        paging = undefined
      })
    }
    async function append() {
      const previous = current
      publish({ ...previous, appending: true, moreError: undefined, morePrompt: undefined })
      try {
        let next = await readTimeline(platform, forYou, { after: previous.cursor })
        if (!active) return
        let posts = mergeTimeline(previous.posts, next.posts, ++order.current)
        // A refreshed platform page can overlap an entire cached batch. Give
        // it one more chance, without looping on a feed that stopped moving.
        if (posts === previous.posts && next.cursor && !document.hidden) {
          next = await readTimeline(platform, forYou, { after: next.cursor })
          if (!active) return
          posts = mergeTimeline(previous.posts, next.posts, ++order.current)
        }
        publish({
          posts,
          cursor: next.cursor,
          moreError: posts === previous.posts && next.cursor ? '暂未加载到新动态' : undefined,
        })
      } catch (error) {
        publish({
          ...previous,
          appending: false,
          moreError: (error as Error).message,
          morePrompt: error instanceof PlatformPrompt ? error.page : undefined,
        })
      }
    }
    const refresh = shareRefresh(async () => {
      // The native reader is shared with pagination. Keep any page already
      // in flight and use its latest cursor when fetching new posts.
      if (paging) await paging
      if (!active) return
      lastCheck.current = Date.now()
      const previous = current
      publish({ posts: previous.posts, cursor: previous.cursor, loading: true })
      try {
        const next = await readTimeline(platform, forYou, { retain: previous.moreError ? '' : previous.cursor })
        if (!active) return
        const posts = mergeTimeline(previous.posts, next.posts)
        publish({ posts, cursor: next.cursor })
        return posts.length - previous.posts.length
      } catch (error) {
        if (!active) return
        const e = error as Error
        if (/登录已过期|要求验证|请先登录/.test(e.message)) {
          cache.current.clear()
          publish({ posts: [], cursor: '', error: e.message })
        } else {
          publish({
            ...previous,
            appending: false,
            loading: false,
            error: e.message,
            prompt: e instanceof PlatformPrompt ? e.page : undefined,
          })
        }
      }
    })
    void refresh()
    return () => {
      active = false
    }
  }, [platform, sessions, forYou])
  const current = sessions?.[platform] && result?.sessions === sessions && result.forYou === forYou
  const refresh = current ? result.refresh : undefined
  // Give each signed-in feed its own clock. Refreshing one must not postpone
  // the other, and custom endpoints are only refreshed on request.
  useEffect(() => {
    if (!home || !refresh) return
    let timer: number
    const schedule = () => {
      window.clearTimeout(timer)
      if (document.hidden) return
      const delay = lastCheck.current + refreshInterval - Date.now()
      if (delay <= 0) {
        if (window.scrollY > 32 || document.fullscreenElement || document.querySelector('.post-video.expanded')) {
          timer = window.setTimeout(schedule, 5000)
          return
        }
        void refresh()
      }
      timer = window.setTimeout(schedule, delay > 0 ? delay : refreshInterval)
    }
    schedule()
    document.addEventListener('visibilitychange', schedule)
    return () => {
      window.clearTimeout(timer)
      document.removeEventListener('visibilitychange', schedule)
    }
  }, [home, refresh])
  return current ? result : undefined
}

export function useFeeds({ sources, sessions, samples, demo, xForYou = true }: Snapshot, home: boolean) {
  const [live, setLive] = useState<Partial<Record<Platform, Batch & Refreshable>>>({})
  const sampleMap = useMemo(() => {
    const posts = samples ? platforms.flatMap((id) => parseFeed(id, samples[id], '', true)) : []
    return new Map(posts.map((post) => [post.key, post]))
  }, [samples])
  const validated = useRef<{ platform: Platform; source: Source; posts: Post[] } | null>(null)

  useEffect(() => {
    let active = true
    setLive({})
    if (!demo) {
      for (const id of platforms) {
        const source = sources[id]
        if (!source || sessions?.[id]) continue
        const seed = validated.current
        const validatedSource = seed?.platform === id && seed.source === source
        let posts = validatedSource ? seed.posts : []
        const publish = (batch: Batch) => {
          if (active) setLive((current) => ({ ...current, [id]: { ...batch, refresh } }))
        }
        const refresh = shareRefresh(async () => {
          if (!active) return
          publish({ posts, loading: true })
          try {
            const next = await readSource(id, source)
            if (!active) return
            const keys = new Set(posts.map((post) => post.key))
            posts = next
            publish({ posts })
            return posts.filter((post) => !keys.has(post.key)).length
          } catch (error) {
            publish({ posts: [], error: (error as Error).message })
          }
        })
        if (validatedSource) publish({ posts })
        else void refresh()
      }
    }
    validated.current = null
    return () => {
      active = false
    }
  }, [sources, sessions, demo])

  // Automatic refreshes must never poll an unrelated custom endpoint.
  const activeSessions = demo ? undefined : sessions
  const order = useRef(0)
  const ig = useSessionTimeline('ig', activeSessions, false, home, order)
  const x = useSessionTimeline('x', activeSessions, xForYou, home, order)
  const timelines = { ig, x }

  const batch = (id: Platform) => (sessions?.[id] ? timelines[id] : live[id])
  async function refresh(scope: Platform | 'all' = 'all') {
    if (demo) return
    const targets = (scope === 'all' ? platforms : [scope]).map(batch).filter((item) => item !== undefined)
    if (!targets.length) return
    const counts = await Promise.all(targets.map((item) => item.refresh()))
    // Errors are already shown on the relevant platform's notice.
    if (!counts.every((n) => n !== undefined)) return
    return counts.reduce((total, n) => total + n, 0)
  }
  const posts = demo ? [...sampleMap.values()] : platforms.flatMap((id) => batch(id)?.posts ?? [])
  const rankedX = xForYou ? x?.posts : undefined
  return {
    sampleMap,
    validated,
    timelines,
    home,
    posts:
      rankedX && rankedX.length === posts.length
        ? rankedX
        : posts.sort((a, b) => (a.page ?? 0) - (b.page ?? 0) || (b.time ?? 0) - (a.time ?? 0)),
    rankedX,
    issues: Object.fromEntries(platforms.map((id) => [id, timelines[id]?.error])),
    emptySessions: platforms.filter(
      (id) => !timelines[id]?.loading && !timelines[id]?.error && timelines[id]?.posts.length === 0,
    ),
    errors: demo
      ? []
      : platforms.flatMap((platform) => {
          const result = batch(platform)
          return result?.error
            ? [{ platform, message: names[platform] + ' · ' + result.error, prompt: result.prompt }]
            : []
        }),
    busy: (scope: Platform | 'all') =>
      !demo && platforms.some((id) => (scope === 'all' || id === scope) && batch(id)?.loading),
    refresh,
  }
}
