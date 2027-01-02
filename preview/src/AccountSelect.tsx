import { useEffect, useLayoutEffect, useRef, useState, type CSSProperties, type KeyboardEvent } from 'react'
import { createPortal } from 'react-dom'
import { HugeiconsIcon } from '@hugeicons/react'
import UserSwitchIcon from '@hugeicons/core-free-icons/UserSwitchIcon'
import { Check, Plus } from 'lucide-react'
import { AccountAvatar, AccountPickerTrigger } from './AccountPicker'
import { GlassButtonGroupItem } from './lib/glass-button-group'
import { GlassPopupAnchor, GlassPopupSurface, useGlassPopup } from './lib/glass-popup'
import { accountPlacement, quickAccountPlacement, type Accounts, type Platform, type SelectAccount } from './previewAccounts'

type Props = {
  site: Platform
  label: string
  accounts: Accounts
  onAccount: SelectAccount
} & (
  | { kind: 'directory'; maxFaces: number; active: boolean }
  | { kind: 'actions'; index: number; onPicked: () => void }
)

// The directory keeps GlassSelect. Quick switching uses a solid, content-sized list.
// Mount the glass on an avatar stack only while its list is out. At rest it has no backing pill.
export function AccountSelect(props: Props) {
  const { site, label, accounts, onAccount } = props
  const popup = useGlassPopup({ opening: 'stretch' })
  const [trigger, setTrigger] = useState<HTMLButtonElement | null>(null)
  const [closing, setClosing] = useState(false)
  const [raised, setRaised] = useState(false)
  const slot = useRef<HTMLDivElement>(null)
  const thumb = useRef<HTMLSpanElement>(null)
  const picked = useRef(false)
  const exitGuard = useRef<number | undefined>(undefined)
  const panel = useRef<HTMLDivElement>(null)
  const list = useRef<HTMLDivElement>(null)
  const action = props.kind === 'actions'
  const active = action || props.active
  const open = !!trigger && !closing
  const ready = !action || raised
  const layer = trigger?.closest<HTMLElement>(action ? '.reader-page' : '.settings-layer')
  const id = 'picker-' + site
  const anchor = <GlassPopupAnchor popup={popup} />

  function finish() {
    clearTimeout(exitGuard.current)
    if (action && picked.current) {
      // Do not flash the other shortcuts while the whole menu fades away.
      props.onPicked()
      return
    }
    setTrigger(null)
    setClosing(false)
    setRaised(false)
    picked.current = false
  }
  function close(handle?: string) {
    if (!trigger || closing) return
    if (handle) {
      onAccount(site, handle)
      picked.current = true
    }
    trigger.focus({ preventScroll: true })
    if (!ready || matchMedia('(prefers-reduced-motion: reduce)').matches) finish()
    else setClosing(true)
  }
  function toggle(button: HTMLButtonElement) {
    if (trigger) close()
    else setTrigger(button)
  }
  useEffect(() => {
    if (!active) { setTrigger(null); setClosing(false); picked.current = false }
  }, [active])
  // The slot stays in the toolbar, even if its original position was scrolled.
  // Move the same glass button into the header before growing the surface below it.
  useLayoutEffect(() => {
    if (!trigger || !action || !slot.current) return
    const home = slot.current
    const host = trigger.closest<HTMLElement>('.action-position')!
    host.dataset.accountMode = ''
    const position = () => {
      const box = host.getBoundingClientRect(), origin = home.getBoundingClientRect()
      const { buttonTop } = quickAccountPlacement(box.height, origin.height)
      home.style.setProperty('--lift', (box.top + buttonTop - origin.top) + 'px')
    }
    position()
    const observer = new ResizeObserver(position)
    observer.observe(host)
    observer.observe(home)
    // Let the actual CSS transition finish. No extra delay for reduced motion.
    const lift = trigger.getAnimations?.().find(a => 'transitionProperty' in a && a.transitionProperty === 'translate')
    let disposed = false
    const reveal = () => { if (!disposed) setRaised(true) }
    if (lift) void lift.finished.then(reveal, reveal)
    else reveal()
    return () => {
      disposed = true
      observer.disconnect()
      delete host.dataset.accountMode
      home.style.removeProperty('--lift')
    }
  }, [trigger, action])

  // WebGL finishes its own hold animation. A guard also releases a lost graphics context.
  useEffect(() => {
    if (!closing) return
    const guard = action ? 165 : panel.current?.hasAttribute('data-glass-off') ? 205 : 480
    exitGuard.current = window.setTimeout(finish, guard)
    return () => clearTimeout(exitGuard.current)
  }, [closing])

  useLayoutEffect(() => {
    const card = panel.current, options = list.current
    if (!ready || !trigger || !layer || !card || !options) return
    // Canvas can be unavailable even when the browser supports backdrop-filter.
    // In that case GlassPopup cannot initialize either canvas, so use the CSS stretch.
    if (!action && !card.querySelector('canvas')?.getContext('2d')) card.dataset.glassOff = ''
    const host = trigger.closest<HTMLElement>(action ? '.action-position' : '.platform-editor')
    if (!host) return
    const scroller = action ? null : trigger.closest<HTMLElement>('.platform-catalog')
    const indicator = thumb.current
    const dock = action ? layer.querySelector<HTMLElement>('.dock') : null
    const scrollHint = () => {
      if (!indicator) return
      const { clientHeight: height, scrollHeight, scrollTop } = options
      const range = scrollHeight - height
      indicator.hidden = range < 1 || height < 40
      if (indicator.hidden) return
      const track = height - 20
      const size = Math.max(18, track * height / scrollHeight)
      indicator.style.height = size + 'px'
      indicator.style.transform = 'translateY(' + (Math.min(1, Math.max(0, scrollTop / range)) * (track - size)) + 'px)'
    }
    function place() {
      if (!layer || !trigger || !card || !options || !host) return
      const frame = layer.getBoundingClientRect(), box = host.getBoundingClientRect()
      const key = trigger.getBoundingClientRect()
      const { side, top, maxHeight, gap } = action
        ? quickAccountPlacement(box.height, slot.current?.getBoundingClientRect().height || key.height)
        : { ...accountPlacement(box.height, key.top - box.top, key.bottom - box.top, options.scrollHeight + 12, 12), gap: 12 }
      const w = Math.min(264, Math.max(1, frame.width - 32))
      const mid = key.left + key.width / 2 - frame.left
      const left = Math.max(12, Math.min(frame.width - w - 12, action ? mid - w / 2 : key.right - frame.left - w))
      options.style.maxHeight = Math.max(0, maxHeight - 12) + 'px'
      card.style.width = w + 'px'
      card.style.left = left + 'px'
      card.style.top = box.top - frame.top + top + 'px'
      card.dataset.side = side === 'above' ? 'top' : 'bottom'
      if (!action) {
        card.style.setProperty('--select-x', (mid - left) + 'px')
        card.style.setProperty('--select-start', String(Math.min(1, key.width / w)))
        card.style.setProperty('--select-gap', (side === 'above' ? gap : -gap) + 'px')
      }
      if (dock) {
        const bar = dock.getBoundingClientRect()
        const bottom = box.top + top + Math.min(options.scrollHeight + 12, maxHeight)
        host.toggleAttribute('data-accounts-cover-dock', key.top < bar.bottom && bottom > bar.top)
      }
      scrollHint()
    }
    place()
    const observer = new ResizeObserver(place)
    for (const node of [host, trigger, layer, options]) observer.observe(node)
    scroller?.addEventListener('scroll', place)
    const initial = options.querySelector<HTMLElement>('[aria-selected=true]') ?? options.querySelector<HTMLElement>('button[role=option]')
    const focusTarget = initial ?? card
    focusTarget.focus({ preventScroll: true })
    if (initial) options.scrollTop = initial.offsetTop - (options.clientHeight - initial.offsetHeight) / 2
    scrollHint()
    options.addEventListener('scroll', scrollHint, { passive: true })
    return () => {
      observer.disconnect()
      options.removeEventListener('scroll', scrollHint)
      delete host.dataset.accountsCoverDock
      scroller?.removeEventListener('scroll', place)
    }
  }, [trigger, layer, action, ready])

  function keys(event: KeyboardEvent<HTMLDivElement>) {
    // Stop the platform toolbar from consuming navigation inside the portalled list.
    event.stopPropagation()
    if (event.key === 'Tab') { event.preventDefault(); close(); return }
    const items = Array.from(list.current!.querySelectorAll<HTMLElement>('button[role=option]'))
    if (!items.length) return
    const index = items.indexOf(document.activeElement as HTMLElement)
    const step = { ArrowDown: index + 1, ArrowUp: index - 1, Home: 0, End: items.length - 1 }[event.key]
    if (step === undefined) return
    event.preventDefault()
    items[(step + items.length) % items.length].focus()
  }

  return <>
    {action ? (
      <div className="account-action-slot" ref={slot}>
        <GlassButtonGroupItem asChild>
          <button type="button" className="platform-action account-action" data-action="accounts"
            data-glass-host="" data-glass-fill="" style={{ '--order': props.index } as CSSProperties}
            aria-haspopup="listbox" aria-expanded={open} aria-controls={open && ready ? id : undefined}
            onClick={e => toggle(e.currentTarget)}>
            {anchor}
            <HugeiconsIcon icon={UserSwitchIcon} size={22} strokeWidth={1.65} aria-hidden="true" />
            <span>切换账号</span>
          </button>
        </GlassButtonGroupItem>
      </div>
    ) : (
      <AccountPickerTrigger site={site} label={label} accounts={accounts} maxFaces={props.maxFaces}
        open={open} anchor={trigger ? anchor : null} onToggle={e => toggle(e.currentTarget)} />
    )}
    {active && layer && createPortal(
      <div className="platform-accounts-layer" data-source={props.kind} data-glass-skip="">
        <button className="platform-accounts-dismiss" aria-label="收起账号列表" type="button" tabIndex={-1} onClick={() => close()} />
        {ready && <div className="platform-accounts-popup" ref={panel} data-glass-popup={action ? undefined : ''} data-glass-skip=""
          data-open={open ? '' : undefined} data-ending-style={closing ? '' : undefined}
          tabIndex={-1} onKeyDown={keys}
          onAnimationEnd={e => {
            if (closing && (e.animationName === 'glass-hold' || e.animationName === 'account-return' || e.animationName === 'account-fold')) finish()
          }}>
          {!action && <GlassPopupSurface popup={popup} />}
          <div className="account-select-list" role="listbox" ref={list} id={id} aria-label={label + ' 的账号'}>
            {accounts.saved.map((profile, i) => {
              const current = accounts.active === profile.handle
              return (
                <button type="button" role="option" key={profile.handle} className="account-detail"
                  aria-selected={current} aria-current={current || undefined} tabIndex={current ? 0 : -1}
                  style={{ '--glass-i': i } as CSSProperties} onClick={() => close(profile.handle)}>
                  <span className="pik-portrait">
                    <AccountAvatar site={site} profile={profile} />
                    {current && <span className="pik-tick"><Check size={12} strokeWidth={3} aria-label="当前账号" /></span>}
                  </span>
                  <span>{profile.name}<small>{profile.label ?? profile.handle}</small></span>
                </button>
              )
            })}
            {accounts.addLabel && <button type="button" role="option" aria-selected="false"
              className="account-detail live-add" tabIndex={accounts.active ? -1 : 0}
              onClick={() => close('+add')}>
              <span className="pik-portrait"><Plus size={20} aria-hidden="true" /></span>
              <span>{accounts.addLabel}</span>
            </button>}
            {!accounts.addLabel && !accounts.saved.length && <div role="option" aria-disabled="true" aria-selected="false" className="account-detail">暂无登录账号</div>}
          </div>
          {action && <span ref={thumb} aria-hidden="true" className="account-scroll-thumb" hidden />}
        </div>}
      </div>, layer
    )}
  </>
}
