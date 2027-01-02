import { type ReactNode, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { Check, Grid2X2, Plus } from 'lucide-react'
import { GlassSearch } from './lib/glass-search'
import { PlatformGlass } from './PlatformGlass'
import { platformEntry } from './platformLookup'

const groups = [
  { value: 'pinned', label: '已添加', icon: <Check /> },
  { value: 'available', label: '可添加', icon: <Plus /> },
  { value: 'samples', label: '示例', icon: <Grid2X2 /> },
] as const

type Props = {
  items: readonly { value: string; label: string; icon: ReactNode }[]
  order: readonly string[]
  onLocate: (id: string) => void
}

/** Local only. Choosing an item rotates the existing ring, never the user's dock. */
export function PlatformSearch({ items, order, onLocate }: Props) {
  const field = useRef<HTMLDivElement>(null)
  const dismiss = useRef<() => void>(null)
  const [engaged, setEngaged] = useState(false)
  const layers = useMemo(() => {
    const entries = items.map(item => ({ ...platformEntry(item.value, item.label, order), icon: item.icon }))
    return groups.map(group => ({
      ...group,
      items: entries.filter(item => item.scope === group.value),
    })).filter(layer => layer.items.length)
  }, [items, order])

  // Some mobile keyboards reduce only the visual viewport. Keep the list scrollable
  // above them without shifting the dock or the carousel.
  useLayoutEffect(() => {
    if (!engaged) return
    const root = field.current!
    const viewport = window.visualViewport
    function measure() {
      const bottom = viewport ? viewport.height + viewport.offsetTop : window.innerHeight
      const bounds = root.getBoundingClientRect()
      const room = Math.min(bottom, root.parentElement!.getBoundingClientRect().bottom) - bounds.bottom
      root.style.setProperty('--search-room', Math.max(56, room - 12) + 'px')
    }
    measure()
    viewport?.addEventListener('resize', measure)
    viewport?.addEventListener('scroll', measure)
    window.addEventListener('resize', measure)
    return () => {
      viewport?.removeEventListener('resize', measure)
      viewport?.removeEventListener('scroll', measure)
      window.removeEventListener('resize', measure)
    }
  }, [engaged])

  function close() {
    dismiss.current?.()
    setEngaged(false)
  }

  return (
    <>
      {engaged && <button className="platform-search-outside" type="button" aria-label="关闭平台搜索"
        tabIndex={-1} onClick={close} />}
      <div ref={field} className="platform-search" onFocusCapture={() => setEngaged(true)}
        onBlurCapture={e => {
          if (e.relatedTarget instanceof Element && !e.currentTarget.contains(e.relatedTarget)
            && !e.relatedTarget.closest('.platform-search-outside')) close()
        }}>
        <GlassSearch surfaceLayer={PlatformGlass} dismissRef={dismiss} label="搜索平台" placeholder="搜索平台" empty="未找到匹配的平台"
          layers={layers} className="platform-search-field"
          onAction={item => {
            close()
            onLocate(item.value)
          }} />
      </div>
    </>
  )
}
