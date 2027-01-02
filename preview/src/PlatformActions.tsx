import { useEffect, useLayoutEffect, useRef, useState, type CSSProperties } from 'react'
import { HugeiconsIcon } from '@hugeicons/react'
import StatusIcon from '@hugeicons/core-free-icons/StatusIcon'
import Film01Icon from '@hugeicons/core-free-icons/Film01Icon'
import CompassIcon from '@hugeicons/core-free-icons/CompassIcon'
import SparklesIcon from '@hugeicons/core-free-icons/SparklesIcon'
import UserCheck01Icon from '@hugeicons/core-free-icons/UserCheck01Icon'
import HistoryIcon from '@hugeicons/core-free-icons/HistoryIcon'
import Search01Icon from '@hugeicons/core-free-icons/Search01Icon'
import Settings01Icon from '@hugeicons/core-free-icons/Settings01Icon'
import UserIcon from '@hugeicons/core-free-icons/UserIcon'
import Note02Icon from '@hugeicons/core-free-icons/Note02Icon'
import Location01Icon from '@hugeicons/core-free-icons/Location01Icon'
import HashtagIcon from '@hugeicons/core-free-icons/HashtagIcon'
import PlaySquareIcon from '@hugeicons/core-free-icons/PlaySquareIcon'
import UserMultipleIcon from '@hugeicons/core-free-icons/UserMultipleIcon'
import FavouriteIcon from '@hugeicons/core-free-icons/FavouriteIcon'
import Bookmark02Icon from '@hugeicons/core-free-icons/Bookmark02Icon'
import { GlassButtonGroup, GlassButtonGroupItem } from './lib/glass-button-group'
import { AccountSelect } from './AccountSelect'
import type { Accounts, SelectAccount } from './previewAccounts'
import type { ActionSite, PlatformAction } from './platform'

// Each platform supplies its own ordered actions. Only their drawings are shared.
const marks = {
  stories: StatusIcon, reels: Film01Icon, explore: CompassIcon,
  'for-you': SparklesIcon, 'x-following': UserCheck01Icon, history: HistoryIcon, profile: UserIcon,
  search: Search01Icon, settings: Settings01Icon,
  notes: Note02Icon, nearby: Location01Icon, topics: HashtagIcon,
  recommend: PlaySquareIcon, following: UserMultipleIcon, liked: FavouriteIcon, favorites: Bookmark02Icon,
}

// Keep the rim fine on dark footage. The default clear lens is tuned for
// brighter backgrounds, where its reflection is much less pronounced.
const optics = { rim: 0.55, rimWidth: 0.65, bevel: 0.52, inner: 0.3, shadow: 0.64, mirror: 0.1 }

type Menu = {
  trigger: HTMLElement
  closing?: PlatformAction['id'] | 'dismiss'
}

export function usePlatformActions(site: ActionSite, select: (action: PlatformAction) => void,
  accounts: Accounts, onAccount: SelectAccount) {
  const [menu, setMenu] = useState<Menu | null>(null)
  const position = useRef<HTMLDivElement>(null)
  const open = !!menu && !menu.closing
  const actions = !accounts.addLabel ? site.actions : site.actions.filter(action =>
    (site.value !== 'ig' || action.id === 'reels') && (site.value !== 'xhs' || action.id === 'notes'))
  const clear = () => setMenu(null)

  function dismiss(action?: PlatformAction) {
    if (!menu || menu.closing) return
    menu.trigger.focus({ preventScroll: true })
    if (action) select(action)
    // Do not leave an exiting toolbar over the sheet or steal focus from X's search field.
    if (action?.id === 'settings' || action?.id === 'search') return clear()
    if (matchMedia('(prefers-reduced-motion: reduce)').matches) clear()
    else setMenu({ ...menu, closing: action?.id ?? 'dismiss' })
  }

  function toggle(trigger: HTMLElement) {
    if (open) dismiss()
    else setMenu({ trigger })
  }

  useLayoutEffect(() => {
    if (!menu || menu.closing || !position.current) return
    const dock = menu.trigger.closest<HTMLElement>('.dock')!
    const stack = position.current.querySelector<HTMLElement>('[role=toolbar]')!
    // In a short landscape viewport a button can overlap the fixed dock.
    const top = stack.getBoundingClientRect().top
    const bar = dock.getBoundingClientRect()
    position.current.toggleAttribute('data-covers-dock', top < bar.bottom && top + stack.offsetHeight > bar.top)
    if (menu.trigger.matches(':focus-visible') && !menu.trigger.closest('[data-glass-pointed]')) {
      stack.querySelector('button')?.focus({ preventScroll: true })
    }
  }, [menu])

  useEffect(() => {
    if (!menu) return
    const trigger = menu.trigger
    const timer = menu.closing ? window.setTimeout(clear, 185) : undefined
    function key(e: KeyboardEvent) {
      if (e.key === 'Escape') {
        e.preventDefault() // Also handles the Android preview's system Back.
        const popup = document.querySelector<HTMLButtonElement>('.reader-page .platform-accounts-dismiss')
        if (popup) return popup.click()
        trigger.focus({ preventScroll: true })
        clear()
      } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        clear()
      }
    }
    function focus(e: FocusEvent) {
      if (e.target instanceof Element && !e.target.closest('.platform-actions, .action-dismiss, .dock, .platform-accounts-layer')) {
        clear()
      }
    }
    window.addEventListener('keydown', key, true)
    document.addEventListener('focusin', focus)
    return () => {
      clearTimeout(timer)
      window.removeEventListener('keydown', key, true)
      document.removeEventListener('focusin', focus)
    }
  }, [menu])

  return {
    open, clear,
    toggle,
    layer: menu && (
      <div className="action-layer" data-platform={site.value} data-closing={menu.closing}>
        <button className="action-dismiss" type="button" aria-label="收起平台功能" tabIndex={-1}
          onClick={() => dismiss()} />
        <div className="action-position" inert={!!menu.closing} data-glass-skip="" ref={position}>
          {/* The outer toolbar owns vertical keyboard navigation. Each nested
              group has its own lens, with no shared backing card or dividers. */}
          <GlassButtonGroup
            orientation="vertical"
            aria-label={site.label + ' 功能'}
            className="platform-actions"
            style={{ '--count': actions.length + 1 } as CSSProperties}
          >
            {actions.map((action, index) => (
              <GlassButtonGroup
                key={action.id}
                className="platform-action"
                surface="liquid"
                size="lg"
                tint={0.945}
                blur={10}
                optics={optics}
                style={{ '--order': index } as CSSProperties}
                onAnimationEnd={event => {
                  if (event.animationName === 'action-in') {
                    event.currentTarget.dispatchEvent(new Event('glass-measure'))
                  }
                }}
              >
                <GlassButtonGroupItem
                  data-action={action.id}
                  data-picked={menu.closing === action.id || undefined}
                  onClick={() => dismiss(action)}
                >
                  <HugeiconsIcon icon={marks[action.id]} size={22} strokeWidth={1.65} aria-hidden="true" />
                  <span>{action.label}</span>
                </GlassButtonGroupItem>
              </GlassButtonGroup>
            ))}
            <AccountSelect key={site.value} kind="actions" index={actions.length}
              site={site.value} label={site.label} accounts={accounts} onAccount={onAccount} onPicked={() => dismiss()} />
          </GlassButtonGroup>
        </div>
      </div>
    ),
  }
}
