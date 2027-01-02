import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { HugeiconsIcon } from '@hugeicons/react'
import Podium from '@hugeicons/core-free-icons/PodiumIcon'
import TennisBall from '@hugeicons/core-free-icons/TennisBallIcon'
import Briefcase from '@hugeicons/core-free-icons/Briefcase03Icon'
import Atom from '@hugeicons/core-free-icons/Atom02Icon'
import Bitcoin from '@hugeicons/core-free-icons/BitcoinCircleIcon'
import CameraVideo from '@hugeicons/core-free-icons/CameraVideoIcon'
import { Cpu, Gamepad2, Popcorn, X } from 'lucide-react'
import { activePauses, toggleTopic, topicIds, topicNames, type Pauses, type Topic } from './xTopics'

const iconProps = { size: 21, strokeWidth: 2, 'aria-hidden': true } as const
const icons = {
  politics: <HugeiconsIcon icon={Podium} {...iconProps} />,
  sports: <HugeiconsIcon icon={TennisBall} className="x-topic-ball" {...iconProps} />,
  business: <HugeiconsIcon icon={Briefcase} {...iconProps} />,
  technology: <HugeiconsIcon icon={Atom} {...iconProps} />,
  entertainment: <Popcorn {...iconProps} />,
  ai: <Cpu {...iconProps} />,
  gaming: <Gamepad2 {...iconProps} />,
  crypto: <HugeiconsIcon icon={Bitcoin} {...iconProps} />,
  video: <HugeiconsIcon icon={CameraVideo} {...iconProps} />,
}

// Demo accounts have independent settings. Keep the session usable if storage is blocked.
const memory = new Map<string, Pauses>()
function read(key: string) {
  if (memory.has(key)) return activePauses(memory.get(key))
  try {
    return activePauses(JSON.parse(localStorage.getItem(key) ?? '{}'))
  } catch {
    return {}
  }
}

export function useTopicPauses(handle: string) {
  // XPreview remounts when a different account is selected.
  const key = 'chuan.preview.x.pauses.v1.' + handle
  const [pauses, setPauses] = useState(() => read(key))
  function save(next: Pauses) {
    setPauses(next)
    try {
      if (Object.keys(next).length) localStorage.setItem(key, JSON.stringify(next))
      else localStorage.removeItem(key)
      memory.delete(key)
    } catch {
      memory.set(key, next)
    }
  }
  useEffect(() => {
    // A suspended WebView can miss the deadline. Check on resume as well.
    const refresh = () => setPauses(read(key))
    function changed(event: StorageEvent) {
      if (event.key === key || event.key === null) refresh()
    }
    const expiry = Math.min(...Object.values(pauses))
    const timer = Number.isFinite(expiry) ? window.setTimeout(refresh, Math.max(0, expiry - Date.now())) : undefined
    window.addEventListener('storage', changed)
    window.addEventListener('pageshow', refresh)
    document.addEventListener('visibilitychange', refresh)
    return () => {
      clearTimeout(timer)
      window.removeEventListener('storage', changed)
      window.removeEventListener('pageshow', refresh)
      document.removeEventListener('visibilitychange', refresh)
    }
  }, [key, pauses])
  return { pauses, toggle: (id: Topic) => save(toggleTopic(pauses, id)), reset: () => save({}) }
}

export function XTopicSheet({ settings, dismiss }: {
  settings: ReturnType<typeof useTopicPauses>; dismiss: () => void
}) {
  const sheet = useRef<HTMLDivElement>(null)
  const closeButton = useRef<HTMLButtonElement>(null)
  const start = useRef(0)
  const close = useCallback(() => {
    const node = sheet.current
    if (!node || node.inert) return
    if (matchMedia('(prefers-reduced-motion: reduce)').matches || !node.animate) {
      dismiss()
      return
    }
    // Continue from the current position, even if the opening animation is still running.
    node.inert = true
    const exit = { duration: 180, easing: 'cubic-bezier(.4,0,.8,.5)', fill: 'forwards' } as const
    node.parentElement?.animate([{ opacity: 0 }], exit)
    node.animate([{ transform: getComputedStyle(node).transform }, { transform: 'translateY(110%)' }], exit)
      .finished.then(dismiss, dismiss)
  }, [dismiss])
  useLayoutEffect(() => {
    const reader = document.querySelector<HTMLElement>('.reader-page')
    const trigger = reader?.querySelector<HTMLElement>('.x-tabs [aria-selected=true]')
    reader?.setAttribute('inert', '')
    closeButton.current?.focus({ preventScroll: true })
    return () => {
      reader?.removeAttribute('inert')
      trigger?.focus({ preventScroll: true })
    }
  }, [])
  useEffect(() => {
    // Android's Back callback dispatches Escape on window rather than the focused button.
    function key(event: KeyboardEvent) {
      if (event.key !== 'Escape') return
      event.preventDefault()
      close()
    }
    window.addEventListener('keydown', key)
    return () => window.removeEventListener('keydown', key)
  }, [close])
  return createPortal(
    <div className="x-popup x-topic-layer" onClick={e => { if (e.target === e.currentTarget) close() }}>
      <div className="x-topic-sheet" ref={sheet} role="dialog" aria-modal="true"
        aria-labelledby="x-topic-title" aria-describedby="x-topic-help"
        onKeyDown={e => {
          if (e.key !== 'Tab') return
          const items = e.currentTarget.querySelectorAll<HTMLButtonElement>('button:not(:disabled)')
          const first = items[0], last = items[items.length - 1]
          if (e.target === (e.shiftKey ? first : last)) {
            e.preventDefault()
            const next = e.shiftKey ? last : first
            next.focus()
          }
        }}>
        <header>
          <h2 id="x-topic-title" onPointerDown={e => {
            if (!e.isPrimary || e.button !== 0) return
            start.current = e.clientY
            e.currentTarget.setPointerCapture(e.pointerId)
          }} onPointerMove={e => {
            if (!e.currentTarget.hasPointerCapture(e.pointerId)) return
            const node = sheet.current!
            node.dataset.pulling = ''
            node.style.setProperty('--pull', Math.max(0, e.clientY - start.current) + 'px')
          }} onPointerUp={e => {
            if (e.currentTarget.hasPointerCapture(e.pointerId) && e.clientY - start.current > 48) close()
          }} onLostPointerCapture={() => {
            const node = sheet.current
            if (!node || node.inert) return
            delete node.dataset.pulling
            node.style.removeProperty('--pull')
          }}>暂停话题推送</h2>
          <button type="button" aria-label="关闭暂停话题推送" ref={closeButton} onClick={close}>
            <X size={22} strokeWidth={2} aria-hidden="true" />
          </button>
        </header>
        <div className="x-topic-picker">
          <p id="x-topic-help">为 24 小时 选择要隐藏的话题</p>
          {topicIds.map(id =>
            <button type="button" role="switch" key={id} aria-checked={!!settings.pauses[id]}
              onClick={() => settings.toggle(id)}>
              {icons[id]}
              {topicNames[id]}
              <span className="x-topic-switch" aria-hidden="true" />
            </button>)}
        </div>
        <button className="x-topic-reset" type="button" onClick={settings.reset}>重置</button>
      </div>
    </div>, document.getElementById('viewer')!)
}
