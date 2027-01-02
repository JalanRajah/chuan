import { useEffect, useLayoutEffect, useRef, useState, type ReactNode } from 'react'
import { AnimatePresence, motion, useIsPresent, useReducedMotion } from 'framer-motion'
import { ChevronLeft, Info, Plus, Undo2 } from 'lucide-react'
import { AccountPicker, AccountRow } from './AccountPicker'
import { loginLink, type ActionSite } from './platform'
import {
  activeProfile, removeProfile, restoreProfile, selectProfile,
  type AccountBook, type Accounts, type Platform, type Profile, type Removal,
} from './previewAccounts'

type Site = ActionSite & { readonly icon: ReactNode }
type LastRemoval = Removal & { site: Platform }
type Props = {
  sites: readonly Site[]
  androidPreview: boolean
  book: AccountBook
  onChange: (site: Platform, group: Accounts, source?: HTMLElement) => boolean
  onBack: () => void
}

export function AccountManager({ sites, androidPreview, book, onChange, onBack }: Props) {
  const [open, setOpen] = useState<Platform | null>(null)
  const [revealed, setRevealed] = useState<string | null>(null)
  const [clippedHandle, setClippedHandle] = useState<string | null>(null)
  const [removal, setRemoval] = useState<LastRemoval | null>(null)
  const [notice, setNotice] = useState('')
  const [maxFaces, setMaxFaces] = useState(5)
  const list = useRef<HTMLDivElement>(null)

  useLayoutEffect(() => {
    const observer = new ResizeObserver(([entry]) => {
      const width = entry.contentRect.width
      setMaxFaces(width < 270 ? 2 : width < 310 ? 3 : 5)
    })
    observer.observe(list.current!)
    return () => observer.disconnect()
  }, [])

  function expand(id: Platform | null) {
    setRevealed(null)
    setOpen(id)
    setNotice('')
  }
  function closePicker() {
    document.getElementById('accounts-' + open)?.focus({ preventScroll: true })
    expand(null)
  }
  function back() {
    if (revealed) {
      list.current?.querySelector<HTMLButtonElement>('.pik-entry[data-revealed] .pik-more')?.focus({ preventScroll: true })
      setRevealed(null)
    } else if (open) closePicker()
    else onBack()
  }
  useEffect(() => {
    function key(event: KeyboardEvent) {
      if (event.key !== 'Escape' || event.defaultPrevented || event.isComposing) return
      event.preventDefault()
      back()
    }
    window.addEventListener('keydown', key, true)
    return () => window.removeEventListener('keydown', key, true)
  })

  // Keep the expanded panel reachable on phones with a short viewport.
  useLayoutEffect(() => {
    if (!open) return
    const scroller = list.current!
    const card = document.getElementById('picker-' + open)
    const trigger = document.getElementById('accounts-' + open)
    if (!card || !trigger) return
    const options = card.querySelector<HTMLElement>('.pik-list')
    const active = options?.querySelector<HTMLButtonElement>('[aria-pressed=true]')
    const entry = active?.closest<HTMLElement>('.pik-entry')
    if (entry && options)
      options.scrollTop = entry.offsetTop - (options.clientHeight - entry.offsetHeight) / 2
    const fit = () => {
      const box = scroller.getBoundingClientRect()
      const start = trigger.getBoundingClientRect().top
      // Prioritise the open card if the trigger and the list cannot both fit.
      const room = box.height - card.offsetHeight - 10
      const gap = trigger.offsetHeight + 10
      const latest = box.top + (room < gap ? Math.max(0, Math.min(10, room)) : room) - gap
      const target = Math.min(latest, Math.max(box.top, start))
      if (Math.abs(start - target) > 0.5) scroller.scrollTop += start - target
    }
    const observer = new ResizeObserver(fit)
    observer.observe(scroller)
    observer.observe(card)
    observer.observe(card.parentElement!)
    if (document.activeElement === document.body)
      (active ?? card.querySelector<HTMLElement>('button, a[href]'))?.focus({ preventScroll: true })
    return () => observer.disconnect()
  }, [open])

  // Keep the action at the original row height. If the handle no longer fits next to it,
  // show the full identifier in the footer, including on devices with larger text.
  useLayoutEffect(() => {
    if (!revealed) return
    const row = list.current?.querySelector<HTMLElement>('.pik-slot:not([inert]) .pik-entry[data-revealed]')
    const handle = row?.querySelector<HTMLElement>('.pik-role')
    if (!row || !handle) return
    row.scrollIntoView({ block: 'nearest', inline: 'nearest' })
    const observer = new ResizeObserver(() => {
      setClippedHandle(handle.scrollWidth > handle.clientWidth ? revealed : null)
    })
    observer.observe(handle)
    return () => observer.disconnect()
  }, [revealed])

  function commit(site: Platform, next: Accounts, message: string, row?: HTMLElement) {
    const stored = onChange(site, next, row)
    setRevealed(null)
    setNotice(stored ? message : message + '，仅本次预览有效')
  }

  function remove(site: Platform, profile: Profile) {
    const before = book[site]
    if (site !== open || profile.handle !== revealed) return
    const keyboard = document.activeElement?.matches(':focus-visible')
    const after = removeProfile(before, profile.handle)
    commit(site, after, '已从本机移除 ' + profile.handle + '，可以撤销')
    setRemoval({ site, before, after, handle: profile.handle })
    if (keyboard) requestAnimationFrame(() => document.querySelector<HTMLButtonElement>('.account-undo button')?.focus())
  }

  function undo() {
    if (!removal) return
    const { site, handle } = removal
    commit(site, restoreProfile(book[site], removal), '已恢复 ' + handle)
    setRemoval(null)
    document.getElementById('accounts-' + site)?.focus({ preventScroll: true })
  }

  return (
    <div className="accounts-page" onClick={e => {
      if (!open || (e.target as Element).closest('.pik-entry, .pik-pill, button, a')) return
      if (revealed) setRevealed(null)
      else if (!(e.target as Element).closest('.account-platform')) closePicker()
    }}>
      <header>
        <button type="button" aria-label={revealed ? "取消移除" : "返回设置"} onClick={revealed ? back : onBack} autoFocus>
          <ChevronLeft size={25} aria-hidden="true" />
        </button>
        <h2>平台与账号</h2>
      </header>
      <div className="account-platforms" ref={list}>
        {sites.map(site => {
          const { value, label, icon } = site
          const accounts = book[value]
          const current = activeProfile(accounts)
          const expanded = open === value
          return (
            <div className="account-platform" key={value}>
              <div className="account-platform-label">
                {icon}
                <span>{label}{current && <small>{current.handle}</small>}</span>
              </div>
              <AccountPicker site={value} label={label} accounts={accounts} maxFaces={maxFaces}
                open={expanded} onToggle={() => expand(expanded ? null : value)}>
                <div className="pik-list" onScroll={event => {
                  if (!revealed || !expanded) return
                  const pane = event.currentTarget
                  const row = pane.querySelector<HTMLElement>('.pik-entry[data-revealed]')
                  if (row && (row.offsetTop + row.offsetHeight <= pane.scrollTop ||
                    row.offsetTop >= pane.scrollTop + pane.clientHeight)) setRevealed(null)
                }} onKeyDown={event => {
                  const step = event.key === 'ArrowDown' ? 1 : event.key === 'ArrowUp' ? -1 : 0
                  if (!step) return
                  const rows = Array.from(event.currentTarget.querySelectorAll<HTMLButtonElement>('.pik-entry:not([inert]) .pik-row'))
                  const current = (event.target as HTMLElement).closest('.pik-entry')?.querySelector<HTMLButtonElement>('.pik-row')
                  if (!current || !rows.includes(current)) return
                  event.preventDefault()
                  setRevealed(null)
                  rows[(rows.indexOf(current) + step + rows.length) % rows.length].focus()
                }}>
                  <AnimatePresence>
                    {accounts.saved.map((profile, index) => (
                      <AccountRow key={profile.handle} site={value} profile={profile} index={index}
                        active={profile.handle === accounts.active} revealed={revealed === profile.handle}
                        onReveal={show => setRevealed(show ? profile.handle : null)}
                        onRemove={() => remove(value, profile)}
                        onClick={row => {
                          if (revealed) setRevealed(null)
                          else if (profile.handle === accounts.active) closePicker()
                          else commit(value, selectProfile(accounts, profile.handle),
                            label + ' 已切换至 ' + profile.handle, row)
                        }} />
                    ))}
                  </AnimatePresence>
                </div>
                <div className="account-ops">
                  {revealed ? (
                    <div className="local-only" id={'local-only-' + value} role="status">
                      {clippedHandle === revealed && <bdi>{revealed}</bdi>}
                      <span><Info size={14} aria-hidden="true" />仅从本机移除，不会注销平台账号</span>
                    </div>
                  ) : (
                    <a className="accent" {...loginLink(site, androidPreview)}
                      title={'前往' + label + '官网登录'} aria-description={'在浏览器中打开' + label + '官方登录入口'}>
                      <Plus size={17} aria-hidden="true" />添加账号
                    </a>
                  )}
                </div>
              </AccountPicker>
            </div>
          )
        })}
      </div>
      <AnimatePresence>
        {removal && <UndoBar removal={removal} onUndo={undo} dismiss={setRemoval} />}
      </AnimatePresence>
      <div role="status" className="sr-only">{notice}</div>
    </div>
  )
}

function UndoBar({ removal, onUndo, dismiss }: {
  removal: LastRemoval
  onUndo: () => void
  dismiss: (value: null) => void
}) {
  const present = useIsPresent()
  const reduce = useReducedMotion()
  const [focused, setFocused] = useState(false)
  const [hovered, setHovered] = useState(false)
  useEffect(() => {
    if (!present || focused || hovered) return
    const timeout = window.setTimeout(() => dismiss(null), 6000)
    return () => window.clearTimeout(timeout)
  }, [present, focused, hovered, removal, dismiss])
  return (
    <motion.div className="account-undo" inert={!present}
      initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: 6 }}
      transition={{ duration: reduce ? 0 : 0.18, ease: 'easeOut' }}
      onFocus={() => setFocused(true)} onBlur={() => setFocused(false)}
      onPointerEnter={event => { if (event.pointerType === 'mouse') setHovered(true) }}
      onPointerLeave={() => setHovered(false)}>
      <span>已移除 <bdi>{removal.handle}</bdi></span>
      <button type="button" aria-label={'撤销移除 ' + removal.handle} onClick={onUndo}>
        <Undo2 size={16} aria-hidden="true" />撤销
      </button>
    </motion.div>
  )
}
