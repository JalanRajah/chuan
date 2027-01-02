// Adapted from Bencho Picker, © 2026 Lorenzo Cabra, MIT. See LICENSES.txt.
import { AnimatePresence, motion, useIsPresent, useReducedMotion } from 'framer-motion'
import { Check, ChevronDown, Ellipsis, Trash2, X } from 'lucide-react'
import { useRef, type MouseEvent, type PointerEvent, type ReactNode } from 'react'
import type { Accounts, Platform, Profile } from './previewAccounts'
import { activeProfile } from './previewAccounts'
import forest from './media/avatar.jpg'
import sea from './media/sea.jpg'
import alps from './media/alps.webp'
import kyoto from './media/kyoto.webp'
import tokyo from './media/tokyo.webp'
import earth from './media/iss040e090540.jpg'
import moon from './media/as11-40-5903.jpg'
import earthrise from './media/as08-14-2383.jpg'

const portraits: Record<Platform, Record<string, string>> = {
  ig: { '@slow.tide': sea, '@haru.frame': kyoto },
  x: { '@nora.wilder': sea, '@adam.marsh': forest, '@priya': alps },
  xhs: { '@wanfeng': tokyo, '@qingmu': kyoto },
  dy: { '@azfilm': earth, '@hillwalk': moon },
}
const extraPortraits = [earthrise, forest, alps, tokyo, kyoto, earth, moon, alps, forest, earthrise, tokyo, kyoto]
const colors = [
  '#f03c97, #f4518f 34%, #f97c7c 68%, #fdb06b',
  '#3c5df0, #4f7cf0 34%, #5fb0f2 68%, #7fe0f0',
  '#12b5a0, #2fc39a 34%, #7bd88a 68%, #c8ec7a',
  '#8b3cf0, #a24fe6 34%, #d071c8 68%, #f6a0b8',
]
export function AccountAvatar({ site, profile }: { site: Platform; profile: Profile }) {
  if (profile.label !== undefined) {
    return profile.photo
      ? <img alt="" draggable={false} className="pik-av" src={profile.photo} />
      : <span aria-hidden="true" className="pik-av live-initial">{Array.from(profile.name)[0]}</span>
  }
  const photo = typeof profile.sampleImage === 'number' ? extraPortraits[profile.sampleImage] : portraits[site][profile.handle]
  if (photo) return <img alt="" draggable={false} className="pik-av" src={photo} />
  const hue = Array.from(profile.handle).reduce((total, c) => total + c.charCodeAt(0), 0) % colors.length
  return <span aria-hidden="true" className="pik-av" style={{ background: 'radial-gradient(circle closest-side,' + colors[hue] + ')' }} />
}

const spring = { type: 'spring', stiffness: 500, damping: 18 } as const
const follow = { type: 'spring', stiffness: 380, damping: 34, mass: 0.7 } as const

interface Props {
  site: Platform
  label: string
  accounts: Accounts
  maxFaces: number
  open: boolean
  onToggle: (event: MouseEvent<HTMLButtonElement>) => void
  children: ReactNode
}

export function AccountPicker({ site, label, accounts, maxFaces, open, onToggle, children }: Props) {
  return (
    <>
      <AccountPickerTrigger {...{site, label, accounts, maxFaces, open, onToggle}} />
      <AnimatePresence initial={false}>
        {open && <Popover site={site} label={label}>{children}</Popover>}
      </AnimatePresence>
    </>
  )
}

/** The same borderless trigger can anchor either an inline picker or a floating list. */
export function AccountPickerTrigger({ site, label, accounts, maxFaces, open, onToggle, anchor }: Omit<Props, 'children'> & { anchor?: ReactNode }) {
  const reduce = useReducedMotion()
  const active = activeProfile(accounts)
  // Show all signed-in identities. The front avatar is the one currently in use.
  const profiles = active ? [active, ...accounts.saved.filter(p => p !== active)] : accounts.saved
  const overflow = profiles.length > maxFaces
  const shown = profiles.slice(0, overflow ? maxFaces - 1 : maxFaces)
  const width = shown.length ? 28 + 18 * (shown.length - 1) : 0
  return (
    <button type="button" className="pik-pill" id={'accounts-' + site}
      aria-label={label + ' 账号，' + (profiles.length ? '共 ' + profiles.length + ' 个' : '未登录')}
      data-glass-host={anchor ? '' : undefined} aria-haspopup={anchor !== undefined ? 'listbox' : undefined}
      aria-expanded={open} aria-controls={open ? 'picker-' + site : undefined} onClick={onToggle}>
      {anchor}
      <span className="pik-rail" aria-hidden="true" style={{ width }}>
        <AnimatePresence initial={false}>
          {shown.map((profile, i) => (
            <motion.span className="pik-face" key={profile.handle} style={{ zIndex: shown.length - i }}
              initial={reduce ? false : { scale: 0.2, opacity: 0, x: i * 18, y: -10, rotate: -22 }}
              animate={{ scale: 1, opacity: 1, x: i * 18, y: 0, rotate: 0 }}
              exit={{ scale: 0.2, opacity: 0, y: -6, rotate: 14 }}
              transition={reduce ? { duration: 0 } : {
                ...spring, mass: 0.8, x: follow, y: follow, scale: follow, opacity: { duration: 0.16 },
              }}>
              <AccountAvatar site={site} profile={profile} />
            </motion.span>
          ))}
        </AnimatePresence>
      </span>
      {!shown.length && <span className="pik-say">未登录</span>}
      {overflow && <span className="pik-say">+{profiles.length - shown.length}</span>}
      <ChevronDown className="pik-chev" size={16} aria-hidden="true" />
    </button>
  )
}

function Popover({ site, label, children }: Pick<Props, 'site' | 'label' | 'children'>) {
  const present = useIsPresent()
  const reduce = useReducedMotion()
  return (
    <motion.div className="pik-slot" inert={!present}
      initial={{ height: 0 }} animate={{ height: 'auto' }} exit={{ height: 0 }}
      transition={{ duration: reduce ? 0 : 0.22, ease: [0.22, 1, 0.36, 1] }}>
      <motion.div className="pik-card" id={'picker-' + site} role="group" aria-label={label + ' 的账号'}
        initial={reduce ? false : { opacity: 0, y: -10, scaleX: 0.86, scaleY: 0.72 }}
        animate={{ opacity: 1, y: 0, scaleX: 1, scaleY: 1 }}
        exit={{ opacity: 0, y: -8, scaleX: 0.92, scaleY: 0.86 }}
        transition={reduce ? { duration: 0 } : { ...spring, mass: 0.9, opacity: { duration: 0.16 } }}>
        {children}
      </motion.div>
    </motion.div>
  )
}

type RowProps = {
  site: Platform
  profile: Profile
  index: number
  active: boolean
  revealed: boolean
  onReveal: (show: boolean) => void
  onRemove: () => void
  onClick: (button: HTMLButtonElement) => void
}

type Swipe = { id: number; x: number; y: number; horizontal: boolean }
const swipeThreshold = 30

export function AccountRow({ site, profile, index, active, revealed, onReveal, onRemove, onClick }: RowProps) {
  const reduce = useReducedMotion()
  const present = useIsPresent()
  const swipe = useRef<Swipe | null>(null)
  const ignoreClick = useRef(false)
  const actionId = 'remove-' + site + '-' + profile.handle

  // Only lock a deliberate sideways drag. The list keeps native vertical scrolling.
  // Finishing a swipe can reveal or hide the action but never removes the account.
  function move(event: PointerEvent<HTMLDivElement>) {
    const start = swipe.current
    if (!start || start.id !== event.pointerId) return
    const dx = start.x - event.clientX
    if (!start.horizontal) {
      const dy = event.clientY - start.y
      if (Math.max(Math.abs(dx), Math.abs(dy)) < 8) return
      ignoreClick.current = true
      if (Math.abs(dx) < Math.abs(dy) * 1.25) {
        swipe.current = null
        return
      }
      start.horizontal = true
      event.currentTarget.setPointerCapture(start.id)
    }
    if (!reduce) {
      const progress = (revealed ? 1 : 0) + dx / (2 * swipeThreshold)
      event.currentTarget.toggleAttribute('data-dragging', true)
      event.currentTarget.style.setProperty('--progress', String(Math.min(1, Math.max(0, progress))))
    }
  }
  function finish(event: PointerEvent<HTMLDivElement>) {
    if (event.type === 'lostpointercapture' && event.target !== event.currentTarget) return
    const start = swipe.current
    if (!start || start.id !== event.pointerId) return
    swipe.current = null
    event.currentTarget.removeAttribute('data-dragging')
    event.currentTarget.style.removeProperty('--progress')
    if (!start.horizontal || event.type !== 'pointerup') return
    const dx = start.x - event.clientX
    if (Math.abs(dx) >= swipeThreshold) onReveal(dx > 0)
  }

  return (
    <motion.div className="pik-entry" inert={!present} data-revealed={revealed || undefined}
      initial={reduce ? false : { opacity: 0, y: -8 }} animate={{ opacity: 1, y: 0, height: 'auto' }}
      transition={reduce ? { duration: 0 } : { ...follow, delay: 0.04 * Math.min(index, 6) + 0.03 }}
      exit={{ height: 0, opacity: 0, transition: { duration: reduce ? 0 : 0.18, ease: [0.22, 1, 0.36, 1] } }}>
      <div className="pik-line"
        onPointerDown={event => {
          if (!event.isPrimary || event.button !== 0) return
          ignoreClick.current = false
          swipe.current = { id: event.pointerId, x: event.clientX, y: event.clientY, horizontal: false }
        }}
        onPointerMove={move} onPointerUp={finish} onPointerCancel={finish} onLostPointerCapture={finish}
        onClickCapture={event => {
          if (ignoreClick.current && event.detail) event.stopPropagation()
          ignoreClick.current = false
        }}>
        <button type="button" className="pik-row"
          aria-label={profile.name + ' ' + profile.handle} aria-pressed={active}
          onClick={event => onClick(event.currentTarget)}
          onKeyDown={event => {
            if (event.key === 'Delete') {
              event.preventDefault()
              onReveal(true)
            }
          }}>
          <span className="pik-portrait" aria-hidden="true">
            <AccountAvatar site={site} profile={profile} />
            <AnimatePresence initial={false}>
              {active && <motion.span className="pik-tick"
                initial={{ scale: 0.4, opacity: 0 }} animate={{ scale: 1, opacity: 1 }}
                exit={{ scale: 0.4, opacity: 0 }}
                transition={reduce ? { duration: 0 } : { ...spring, mass: 0.6 }}>
                <Check size={10} strokeWidth={3.5} />
              </motion.span>}
            </AnimatePresence>
          </span>
          <span className="pik-who">
            <span className="pik-name" dir="auto">{profile.name}</span>
            <span className="pik-role">{profile.handle}</span>
          </span>
        </button>
        <button type="button" className="pik-more" aria-expanded={revealed} aria-controls={actionId}
          aria-label={(revealed ? '取消移除 ' : '显示移除选项 ') + profile.handle}
          onClick={() => onReveal(!revealed)}>
          <Ellipsis aria-hidden="true" size={19} strokeWidth={2.4} />
          <X aria-hidden="true" size={17} strokeWidth={2} />
        </button>
        <div id={actionId} className="pik-reveal" inert={!revealed}>
          <button type="button" className="pik-remove" disabled={!revealed}
            aria-label={'从本机移除 ' + profile.handle} aria-describedby={revealed ? 'local-only-' + site : undefined}
            onClick={onRemove}>
            <span><Trash2 size={14} strokeWidth={2.1} aria-hidden="true" />移除</span>
          </button>
        </div>
      </div>
    </motion.div>
  )
}
