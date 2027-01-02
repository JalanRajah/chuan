type DockGesture = 'tap' | 'slide' | 'cancel'

// Lock the first deliberate direction. Returning to the start never creates a second tap.
export function dockGesture(previous: DockGesture, dx: number, dy: number): DockGesture {
  if (previous !== 'tap' || Math.hypot(dx, dy) <= 7) return previous
  return Math.abs(dx) > Math.abs(dy) ? 'slide' : 'cancel'
}

export function isDockTap(gesture: DockGesture, elapsed: number) {
  return gesture === 'tap' && elapsed < 500
}

type Slot = { tab: HTMLElement; center: number; width: number }
type DockLens = {
  press: (index: number) => boolean
  move: (x: number) => void
  release: (index: number | null) => void
}

function nearest(slots: Slot[], x: number) {
  return slots.reduce((best, slot, i) =>
    Math.abs(x - slot.center) < Math.abs(x - slots[best].center) ? i : best, 0)
}

// One pointer owner for both the liquid lens and WebViews using CSS. A drag only
// previews its target. Tabs, panels and media playback change on release.
export function attachDockGestures(host: HTMLElement, dismiss: () => void, lens?: DockLens) {
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)')
  let start: {
    id: number
    x: number
    y: number
    time: number
    mode: DockGesture
    slots: Slot[]
    left: number
    first: number
    glass: boolean
  } | null = null
  let preview: HTMLElement | undefined
  let blockClick = false

  function down(event: PointerEvent) {
    if (!event.isPrimary || event.button !== 0 || start) return
    const slots = [...host.querySelectorAll<HTMLElement>('[role=tab]')].map(tab => ({
      tab, center: tab.offsetLeft + tab.offsetWidth / 2, width: tab.offsetWidth,
    }))
    if (!slots.length) return
    // The surrounding capsule stays still even as the lens lifts and stretches.
    const left = host.parentElement!.getBoundingClientRect().left
    const tab = (event.target as Element).closest<HTMLElement>('[role=tab]')
    const first = tab ? slots.findIndex(s => s.tab === tab) : nearest(slots, event.clientX - left)
    if (first < 0 || slots[first].tab.matches(':disabled, [aria-disabled=true]')) return
    blockClick = false
    host.dataset.glassPointed = ''
    slots[first].tab.setPointerCapture(event.pointerId)
    start = {
      id: event.pointerId, x: event.clientX, y: event.clientY,
      mode: 'tap', time: event.timeStamp, slots, left, first, glass: lens?.press(first) ?? false,
    }
  }

  function move(event: PointerEvent) {
    if (!start || event.pointerId !== start.id) return
    event.preventDefault()
    const mode = dockGesture(start.mode, event.clientX - start.x, event.clientY - start.y)
    if (mode !== start.mode) dismiss()
    start.mode = mode
    if (mode === 'cancel') return finish(null)
    if (mode !== 'slide') return
    const { slots, left, glass } = start
    const x = event.clientX - left
    if (glass) return lens!.move(x)

    const target = slots[nearest(slots, x)]
    const a = slots[0].center, b = slots[slots.length - 1].center
    const center = reduced.matches ? target.center : Math.max(Math.min(a, b), Math.min(Math.max(a, b), x))
    host.style.setProperty('--dock-lens-left', (center - target.width / 2) + 'px')
    if (preview !== target.tab) {
      if (preview) delete preview.dataset.dockTarget
      preview = target.tab
      preview.dataset.dockTarget = ''
      host.dataset.dockSliding = ''
    }
  }

  function finish(index: number | null) {
    if (!start) return
    const { glass, slots } = start
    start = null
    blockClick = true
    if (glass) lens!.release(index)
    if (preview) {
      delete preview.dataset.dockTarget
      preview = undefined
      delete host.dataset.dockSliding
      host.style.removeProperty('--dock-lens-left')
    }
    if (index !== null) slots[index].tab.click()
  }

  function up(event: PointerEvent) {
    if (!start || event.pointerId !== start.id) return
    event.preventDefault()
    if (event.type !== 'pointerup') return finish(null)
    // A busy WebView can deliver a quick swipe without an intermediate move.
    const mode = dockGesture(start.mode, event.clientX - start.x, event.clientY - start.y)
    if (isDockTap(mode, event.timeStamp - start.time)) return finish(start.first)
    if (mode !== 'slide') return finish(null)
    const target = nearest(start.slots, event.clientX - start.left)
    const tab = start.slots[target].tab
    // A slide back onto the active icon must not open its action menu.
    finish(tab.matches('[aria-selected=true], :disabled, [aria-disabled=true]') ? null : target)
  }

  function cancel() {
    finish(null)
    dismiss()
  }
  const listeners = new AbortController()
  const { signal } = listeners
  host.addEventListener('pointerdown', down, { signal })
  host.addEventListener('pointermove', move, { signal })
  host.addEventListener('pointerup', up, { signal })
  host.addEventListener('pointercancel', up, { signal })
  host.addEventListener('lostpointercapture', up, { signal })
  // A synthetic tap after release could land on a newly opened menu in landscape.
  host.addEventListener('touchend', event => {
    if (event.cancelable) event.preventDefault()
  }, { passive: false, signal })
  // Ignore delayed native clicks, while allowing our own click and keyboard activation.
  host.addEventListener('click', event => {
    if (!blockClick || !event.isTrusted || !event.detail) return
    event.preventDefault()
    event.stopPropagation()
  }, { capture: true, signal })
  host.addEventListener('contextmenu', event => event.preventDefault(), { signal })
  document.addEventListener('dragstart', event => {
    if (start) event.preventDefault()
  }, { capture: true, signal })
  window.addEventListener('pointerdown', event => {
    if (start && start.id !== event.pointerId) cancel()
  }, { capture: true, signal })
  window.addEventListener('keydown', event => {
    if (start && event.key === 'Escape') finish(null)
    delete host.dataset.glassPointed
  }, { capture: true, signal })
  window.addEventListener('resize', cancel, { signal })
  window.addEventListener('blur', cancel, { signal })
  document.addEventListener('visibilitychange', cancel, { signal })
  return () => {
    finish(null)
    listeners.abort()
  }
}
