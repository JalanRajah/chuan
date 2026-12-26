import { useCallback, useLayoutEffect, useRef, useState } from 'react'
import { platformOf, platforms, type Platform } from '../data/model'
import { android, browserCommand } from '../data/runtime'

export const domains = { ig: 'instagram.com', x: 'x.com' }
export const links = { ig: 'https://www.instagram.com/', x: 'https://x.com/home' }
type Page = {
  platform: Platform
  host: string
  post: string
  progress: number
  canBack: boolean
  canForward: boolean
  error: string
}

export function useBrowser(overlay: boolean) {
  const [tab, setTab] = useState<Platform>(platforms[0])
  const [viewport, setViewport] = useState<HTMLElement | null>(null)
  const [page, setPage] = useState<Page>()
  const [failure, setFailure] = useState('')
  const [request, setRequest] = useState(0)
  const pending = useRef<string | undefined>(undefined)

  const select = useCallback((target: Platform, post?: string) => {
    pending.current = post
    setTab(target)
    setFailure('')
    setPage(undefined)
    setRequest((value) => value + 1)
  }, [])
  function open(key: string) {
    if (android) select(platformOf(key), key)
    else window.open(key, '_blank', 'noopener,noreferrer')
  }

  useLayoutEffect(() => {
    function receive(event: Event) {
      const data = (event as CustomEvent<Page>).detail
      if (data.platform === tab) setPage(data)
    }
    window.addEventListener('chuan-page', receive)
    return () => window.removeEventListener('chuan-page', receive)
  }, [tab])

  // CSS owns the chrome. Native Android receives only its usable viewport, not DOM content.
  useLayoutEffect(() => {
    if (!android) return
    let active = true
    const fail = (error: Error) => {
      if (active) setFailure(error.message)
    }
    if (!viewport || !viewport.isConnected || failure) return
    let previous = ''
    function place() {
      if (!viewport || !viewport.isConnected || !active) return
      const rect = viewport.getBoundingClientRect()
      if (rect.height <= 0 || !window.innerHeight) return
      const top = Math.max(0, rect.top / window.innerHeight)
      const bottom = Math.min(1, rect.bottom / window.innerHeight)
      if (top >= bottom || previous === top + '/' + bottom) return
      previous = top + '/' + bottom
      const post = pending.current
      pending.current = undefined
      browserCommand({ action: 'show', platform: tab, top, bottom, overlay, post }).catch(fail)
    }
    place()
    const observer = new ResizeObserver(place)
    observer.observe(viewport)
    window.addEventListener('resize', place)
    return () => {
      active = false
      observer.disconnect()
      window.removeEventListener('resize', place)
    }
  }, [tab, viewport, overlay, request, failure])

  function command(action: 'reload' | 'back' | 'forward' | 'home') {
    if (!android) return
    if (failure || !page) return select(tab)
    browserCommand({ action, platform: tab }).catch(() => select(tab))
  }
  return { tab, page, failure, select, command, setViewport, open }
}
