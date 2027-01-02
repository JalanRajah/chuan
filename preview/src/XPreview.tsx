// iOS-style preview on local data only. The Android browser mounts the actual X page.
import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { Check, ChevronDown, Plus, Search, X } from 'lucide-react'
import { XFeed, matchingPosts } from './XFeed'
import { XTopicSheet, useTopicPauses } from './XTopicSheet'
import type { Profile } from './previewAccounts'
import type { PostId, XView } from './xTimeline'

const lists = {
  space: { label: '航天', posts: ['orbit', 'apollo', 'night'] },
  earth: { label: '地球影像', posts: ['ridge', 'eruption', 'wave', 'harbour'] },
  city: { label: '城市', posts: ['night', 'kyoto', 'lanterns'] },
  travel: { label: '旅行', posts: ['lanterns', 'ridge', 'harbour', 'night'] },
} as const satisfies Record<string, { label: string; posts: readonly PostId[] }>
type List = keyof typeof lists
const allLists = Object.keys(lists) as List[]
type Timeline = 'for-you' | 'following' | List
type Tab = { id: Timeline; label: string }
export type XPage = XView | List | 'search'
type Change = (next: XPage) => void

function TimelineTabs({ page, onPage, active, showTopics, entries, toggle }: {
  page: XPage; onPage: Change; active: boolean; showTopics: () => void
  entries: Tab[]; toggle: (id: List) => void
}) {
  const [menu, open] = useState(false)
  const strip = useRef<HTMLDivElement>(null)
  const trigger = useRef<HTMLButtonElement | null>(null)
  function dismiss() {
    open(false)
    trigger.current?.focus({ preventScroll: true })
  }
  useEffect(() => { if (!active) open(false) }, [active])
  useEffect(() => {
    if (!menu) return
    function handle(event: KeyboardEvent) {
      if (event.key !== 'Escape') return
      event.preventDefault()
      dismiss()
    }
    window.addEventListener('keydown', handle)
    return () => window.removeEventListener('keydown', handle)
  }, [menu])
  useLayoutEffect(() => {
    const host = strip.current
    const tab = host?.querySelector<HTMLElement>('[aria-selected=true]')
    if (!host || !tab) return
    // Keep a single underline in the strip's scroll coordinates, even mid-transition.
    const align = () => {
      const row = host.getBoundingClientRect(), item = tab.getBoundingClientRect()
      if (!item.width) return
      const x = host.scrollLeft + item.left - row.left
      host.style.setProperty('--x-indicator', `translateX(${x}px) scaleX(${item.width / 100})`)
      const next = Math.max(x + item.width - row.width, Math.min(x, host.scrollLeft))
      // Never scroll the post list or the device viewport to reveal a tab.
      host.scrollTo({ left: next })
    }
    align()
    const resize = new ResizeObserver(align)
    resize.observe(host)
    resize.observe(tab)
    return () => resize.disconnect()
  }, [page, entries.length, active])
  return <>
    <div className="x-tabs" role="tablist" aria-label="X 时间线" ref={strip}>
      {entries.map(({ id, label }, index) =>
        <button type="button" role="tab" key={id} aria-selected={page === id} tabIndex={page === id ? 0 : -1}
          aria-haspopup={id === 'for-you' && page === id ? 'dialog' : undefined}
          onKeyDown={event => {
            const next = event.key === 'ArrowRight' ? (index + 1) % entries.length
              : event.key === 'ArrowLeft' ? (index + entries.length - 1) % entries.length
              : event.key === 'Home' ? 0 : event.key === 'End' ? entries.length - 1 : null
            if (next === null) return
            event.preventDefault()
            onPage(entries[next].id)
            strip.current?.querySelectorAll('button')[next].focus({ preventScroll: true })
          }}
          onClick={() => page === 'for-you' && id === page ? showTopics() : onPage(id)}>
          {label}{id === 'for-you' && <ChevronDown size={15} strokeWidth={1.8} aria-hidden="true" />}
        </button>)}
    </div>
    <button type="button" aria-label="管理时间线" aria-haspopup="menu" className="x-add-tab"
      onClick={e => { trigger.current = e.currentTarget; open(true) }}>
      <Plus size={19} aria-hidden="true" />
    </button>
    {menu && <>
      <button className="x-menu-outside" aria-label="关闭菜单" onClick={dismiss} tabIndex={-1} />
      <div className="x-tab-popover" data-menu="lists" role="menu" aria-label="管理时间线">
        {allLists.map((id, i) =>
          <button key={id} type="button" role="menuitemcheckbox" autoFocus={i === 0}
            aria-checked={entries.some(tab => tab.id === id)} onClick={() => {
              if (id === page) onPage('for-you')
              toggle(id)
            }}>
            {lists[id].label}{entries.some(tab => tab.id === id) && <Check aria-hidden="true" size={17} />}
          </button>)}
      </div>
    </>}
  </>
}

export function XPreview({ page, onPage, active, profile }: {
  page: XPage; onPage: Change; active: boolean; profile?: Profile
}) {
  const [pinned, pin] = useState<List[]>(['space', 'earth', 'city'])
  const topics = useTopicPauses(profile?.handle ?? 'guest')
  const [topicsOpen, setTopicsOpen] = useState(false)
  function toggle(id: List) {
    pin(old => old.includes(id) ? old.filter(item => item !== id) : [...old, id])
  }
  const [query, setQuery] = useState('')
  const search = useRef<HTMLInputElement>(null)
  const find = page === 'search'
  const pageTitle = page === 'history' ? '历史' : page === 'profile' ? '个人资料' : ''
  const timelines: Tab[] = [
    { id: 'for-you', label: '为你推荐' },
    { id: 'following', label: '正在关注' },
    ...pinned.map(id => ({ id, label: lists[id].label })),
  ]
  const current = timelines.findIndex(tab => page === tab.id)
  // A single moving strip keeps pages edge-to-edge if a second tap reverses
  // a slide. Mount up to the furthest tab visited and preserve each scroll offset.
  const [furthest, setFurthest] = useState(0)
  useEffect(() => { if (current > furthest) setFurthest(current) }, [current, furthest])
  const normalized = query.trim().toLocaleLowerCase()
  const results = find && normalized ? matchingPosts(normalized) : undefined
  useLayoutEffect(() => {
    if (!find) setQuery('')
    else if (active) search.current?.focus({ preventScroll: true })
  }, [find, active])
  return <div className="x-preview" data-timeline={current >= 0 || undefined}>
    <header className="x-ios-bar">
      {find ? <>
        <label className="x-query">
          <Search size={17} aria-hidden="true" />
          <input type="search" ref={search} value={query} placeholder="搜索 X" aria-label="搜索 X" enterKeyHint="search"
            onKeyDown={e => { if (e.key === 'Enter' && !e.nativeEvent.isComposing) e.currentTarget.blur() }}
            onChange={e => setQuery(e.target.value)} />
          {query && <button type="button" aria-label="清空搜索" onClick={() => {
            setQuery('')
            search.current?.focus()
          }}><X size={16} aria-hidden="true" /></button>}
        </label>
        <button type="button" className="x-cancel" onClick={() => onPage('for-you')}>取消</button>
      </> : pageTitle ? <h1>{pageTitle}</h1> :
        <TimelineTabs page={page} onPage={onPage} active={active} showTopics={() => setTopicsOpen(true)}
          entries={timelines} toggle={toggle} />}
    </header>
    <div className="x-timelines" hidden={current < 0} style={{ transform: `translateX(${-100 * current}%)` }}>
      {timelines.slice(0, Math.max(current, furthest) + 1).map(({ id }, index) => {
        const list = id === 'for-you' || id === 'following' ? null : lists[id]
        return <div className="x-feed-slot" key={id} inert={index !== current}>
          <XFeed active={active && index === current && !topicsOpen} profile={profile}
            view={id === 'following' ? 'following' : 'for-you'} subset={list?.posts} label={list?.label}
            pauses={id === 'for-you' ? topics.pauses : undefined} />
        </div>
      })}
    </div>
    {topicsOpen && <XTopicSheet settings={topics} dismiss={() => setTopicsOpen(false)} />}
    {current < 0 && <div className="x-feed-slot" key={page}>
      <XFeed active={active} profile={profile} view={page === 'history' || page === 'profile' ? page : 'for-you'}
        subset={results} label={find ? '搜索结果' : undefined} />
    </div>}
  </div>
}
