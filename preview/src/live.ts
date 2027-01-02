import { useLayoutEffect, useRef, useState } from 'react'
import type { AccountBook, Platform } from './previewAccounts'

declare global {
  interface Window { chuanLive?: { postMessage: (message: string) => void } }
}

export const liveMode = typeof window !== 'undefined' && location.origin === 'https://appassets.androidplatform.net'
  && new URLSearchParams(location.search).get('live') === '1'

type ShellPage = {
  site: Platform; surface: 'web' | 'login' | 'detail' | 'error'
  video: boolean; host: string; error?: string
}
export type RecentPost = { id: string; author: string }
type Update = { epoch: number; site: Platform } & (
  | { type: 'book'; book: AccountBook }
  | { type: 'reset' }
  | { type: 'page' } & ShellPage
  | { type: 'history'; items: RecentPost[] }
)

export function emptyAccounts(): AccountBook {
  const group = () => ({ saved: [], active: null })
  return { ig: group(), x: group(), xhs: group(), dy: group() }
}

// The local shell only owns navigation. Actual posts stay in the original website WebView.
export function useLive(tab: Platform, modal: boolean, setBook: (book: AccountBook) => void) {
  const [page, setPage] = useState<ShellPage>()
  const [recent, setRecent] = useState<RecentPost[] | null>(null)
  const epoch = useRef(0)
  const startingSite = useRef(tab)
  const send = (type: string, fields: Record<string, unknown> = {}) => {
    if (liveMode) window.chuanLive?.postMessage(JSON.stringify({ type, site: tab, epoch: epoch.current, ...fields }))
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
          setRecent(null)
          setPage(undefined)
          break
        case 'history':
          if (event.site === 'x' && startingSite.current === 'x') setRecent(event.items)
          break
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
      setRecent(null)
      send('select')
    }
  }, [tab])
  const active = page?.site === tab ? page : undefined
  const website = !!active && active.surface !== 'error'
  const header = active?.surface === 'login' || active?.surface === 'detail'
  const covered = modal || recent !== null

  useLayoutEffect(() => {
    if (!liveMode) return
    const root = document.documentElement
    root.toggleAttribute('data-live-site', website)
    root.toggleAttribute('data-live-header', header)
    root.toggleAttribute('data-live-video', !!active?.video)
    function layout() {
      const bounds = [...document.querySelectorAll<HTMLElement>('.reader-page .settings-open, .reader-page .dock, .live-header')]
        .filter(el => el.getClientRects().length && getComputedStyle(el).visibility !== 'hidden')
        .map(el => {
          const box = el.getBoundingClientRect()
          return [box.left, box.top, box.right, box.bottom].map(n => Math.round(n * devicePixelRatio))
        })
      send('layout', { modal: covered, bounds })
    }
    const resize = new ResizeObserver(layout)
    for (const node of document.querySelectorAll('#viewer, .dock, .live-header, .settings-open')) resize.observe(node)
    window.addEventListener('chuan-layout', layout)
    window.addEventListener('resize', layout)
    layout()
    return () => {
      resize.disconnect()
      window.removeEventListener('chuan-layout', layout)
      window.removeEventListener('resize', layout)
    }
  }, [active, tab, covered, website, header])
  return { page: active, header, send, recent, closeHistory: () => setRecent(null) }
}
export type Reader = ReturnType<typeof useLive>
