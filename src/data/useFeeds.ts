import { useEffect, useMemo, useRef, useState } from 'react'
import { parseFeed } from './adapters'
import { names, platforms, type Platform, type Post, type Snapshot, type Source } from './model'
import { readSource } from './runtime'

type Batch = { posts: Post[]; error?: string; loading?: boolean }
export function useFeeds({ sources, samples, demo }: Snapshot) {
  const [live, setLive] = useState<Partial<Record<Platform, Batch>>>({})
  const [reload, setReload] = useState(0)
  const sampleMap = useMemo(() => {
    const posts = samples ? platforms.flatMap((id) => parseFeed(id, samples[id], '', true)) : []
    return new Map(posts.map((post) => [post.key, post]))
  }, [samples])
  const validated = useRef<{ platform: Platform; source: Source; posts: Post[] } | null>(null)

  useEffect(() => {
    let active = true
    const initial: Partial<Record<Platform, Batch>> = {}
    if (!demo)
      for (const id of platforms) {
        const source = sources[id]
        if (!source) continue
        const seed = validated.current
        if (seed && seed.platform === id && seed.source === source) {
          initial[id] = { posts: seed.posts }
          continue
        }
        initial[id] = { posts: [], loading: true }
        const done = (batch: Batch) => {
          if (active) setLive((current) => ({ ...current, [id]: batch }))
        }
        void readSource(id, source).then(
          (posts) => done({ posts }),
          (e) => done({ posts: [], error: e.message }),
        )
      }
    validated.current = null
    setLive(initial)
    return () => {
      active = false
    }
  }, [sources, demo, reload])

  const posts = demo ? [...sampleMap.values()] : platforms.flatMap((p) => live[p]?.posts ?? [])
  return {
    sampleMap,
    validated,
    posts: posts.sort((a, b) => (b.time ?? 0) - (a.time ?? 0)),
    errors: demo
      ? []
      : platforms.filter((id) => live[id]?.error).map((id) => names[id] + ' · ' + live[id]?.error),
    busy: !demo && platforms.some((id) => live[id]?.loading),
    refresh: () => setReload((i) => i + 1),
  }
}
