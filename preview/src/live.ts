import { useLayoutEffect, useRef, useState } from 'react'
import type { AccountBook, Platform } from './previewAccounts'

declare global {
  interface Window { chuanLive?: { postMessage: (message: string) => void } }
}

export const liveMode = typeof window !== 'undefined' && location.origin === 'https://appassets.androidplatform.net'
  && new URLSearchParams(location.search).get('live') === '1'

export type LivePost = {
  id: string; handle: string; name: string; age: string; body: string; avatar: string
  photos: string[]; counts: string[]; video: boolean; liked: boolean; bookmarked: boolean
}
type ShellPage = {
  site: Platform; surface: 'web' | 'login' | 'detail' | 'official' | 'feed' | 'opening' | 'post' | 'error'
  video: boolean; host: string; error?: string; openingId?: string
}
type Timeline = 'for-you' | 'x-following'
type Update = { epoch: number; site: Platform } & (
  | { type: 'book'; book: AccountBook }
  | { type: 'reset' }
  | { type: 'page' } & ShellPage
  | { type: 'posts'; items: LivePost[]; timeline?: Timeline }
  | { type: 'following-empty' }
  | { type: 'empty'; reason: string }
)
export function emptyAccounts(): AccountBook {
  const group = () => ({ saved: [], active: null })
  return { ig: group(), x: group(), xhs: group(), dy: group() }
}
export function mergePosts(current: LivePost[], items: LivePost[]) {
  const ids = new Set(current.map(item => item.id))
  const fresh = items.filter(item => {
    if (!/^\d{1,24}$/.test(item.id) || ids.has(item.id)) return false
    ids.add(item.id)
    return true
  })
  return fresh.length ? [...current, ...fresh] : current
}

// The shell has no credential APIs. It only sends typed UI actions to its own host.
export function useLive(tab: Platform, modal: boolean, setBook: (book: AccountBook) => void) {
  const [page, setPage] = useState<ShellPage>()
  const [rows, setRows] = useState<LivePost[]>([])
  const [end, setEnd] = useState('')
  const [query, setQuery] = useState('')
  const [timeline, setTimeline] = useState<Timeline>('for-you')
  const [noFollowing, setNoFollowing] = useState(false)
  const [generation, setGeneration] = useState(0)
  const history = useRef(new Map<string, LivePost>())
  const epoch = useRef(0)
  const startingSite = useRef(tab)
  const send = (type: string, fields: Record<string, unknown> = {}) => {
    if (liveMode) window.chuanLive?.postMessage(JSON.stringify({ type, site: tab, epoch: epoch.current, ...fields }))
  }
  function resetFeed(mode: Timeline = 'for-you') {
    setTimeline(mode)
    setNoFollowing(false)
    setRows([])
    setEnd('')
    setQuery('')
    setGeneration(n => n + 1)
  }
  useLayoutEffect(() => {
    if (!liveMode) return
    function receive(message: Event) {
      const event = (message as CustomEvent<Update>).detail
      if (!event || event.epoch < epoch.current) return
      epoch.current = event.epoch
      switch (event.type) {
        case 'page': setPage(event); break
        case 'book': setBook(event.book); break
        case 'reset':
          if (event.site === 'x') {
            history.current.clear()
            resetFeed()
          }
          setPage(undefined)
          break
        case 'posts':
          if (event.timeline) setTimeline(event.timeline)
          setNoFollowing(false)
          setRows(previous => mergePosts(previous, event.items))
          setEnd('')
          break
        case 'following-empty':
          setTimeline('x-following')
          setNoFollowing(true)
          setRows([])
          setEnd('')
          break
        case 'empty': setEnd(event.reason); break
      }
    }
    window.addEventListener('chuan-live', receive)
    send('ready', { site: startingSite.current })
    return () => window.removeEventListener('chuan-live', receive)
  }, [])
  useLayoutEffect(() => {
    if (!liveMode) return
    if (startingSite.current !== tab) {
      startingSite.current = tab
      setQuery('')
      send('select')
    }
  }, [tab])
  const active = page?.site === tab ? page : undefined
  const website = !!active && active.surface !== 'feed' && active.surface !== 'opening' && active.surface !== 'error'
  const header = active?.surface === 'opening' || (website && active.surface !== 'web')

  useLayoutEffect(() => {
    if (!liveMode) return
    const root = document.documentElement
    root.toggleAttribute('data-live-site', website)
    root.toggleAttribute('data-live-header', header)
    root.toggleAttribute('data-live-video', !!active?.video)
    const search = document.getElementById('topsearch')
    function layout() {
      const bounds = [...document.querySelectorAll<HTMLElement>('.reader-page .settings-open, .reader-page .dock, .reader-page #topsearch, .live-header')]
        .filter(el => el.getClientRects().length && getComputedStyle(el).visibility !== 'hidden')
        .map(el => {
          const box = el.getBoundingClientRect()
          return [box.left, box.top, box.right, box.bottom].map(n => Math.round(n * devicePixelRatio))
        })
      send('layout', { modal: modal || (!website && !!search && search.dataset.phase !== 'closed'), bounds })
    }
    const resize = new ResizeObserver(layout)
    for (const node of document.querySelectorAll('#viewer, .dock, #topsearch, .live-header')) resize.observe(node)
    const changes = new MutationObserver(layout)
    if (search) changes.observe(search, { attributes: true, attributeFilter: ['data-phase'] })
    window.addEventListener('chuan-layout', layout)
    window.addEventListener('resize', layout)
    layout()
    return () => {
      resize.disconnect()
      changes.disconnect()
      window.removeEventListener('chuan-layout', layout)
      window.removeEventListener('resize', layout)
    }
  }, [active, tab, modal, website, header])
  return { page: active, website, header, rows, end, generation, history: history.current, send,
    timeline, noFollowing, resetFeed, setEnd, query, setQuery }
}
export type Reader = ReturnType<typeof useLive>
