/** Pull the settings sheet down without interfering with horizontal gestures or the editor. */
export function attachSettingsPull(layer: HTMLElement, dismiss: () => void) {
  const surface = layer.querySelector<HTMLElement>('.settings-sheet')!
  const marker = 'data-pulling'
  const property = '--sheet-pull'
  let start: {
    id: number
    x: number
    y: number
    time: number
    extent: number
    dragging: boolean
  } | null = null
  let suppressClick = false

  function reset() {
    start = null
    layer.removeAttribute(marker)
    layer.style.removeProperty(property)
  }

  function down(event: PointerEvent) {
    if (start) {
      suppressClick = true
      reset()
      return
    }
    if (!event.isPrimary || event.button !== 0) return
    suppressClick = false
    const target = event.target as Element
    // Text selection and scrolling inside account lists must never pull the sheet.
    if (target.closest('.platform-search, .platform-search-outside, .platform-accounts, .platform-accounts-layer')) return
    if ((target.closest('.platform-catalog')?.scrollTop ?? 0) > 0) return
    // Leave a scrolled list alone. The header is always a drag target.
    if ((target.closest('.settings-controls')?.scrollTop ?? 0) > 0) return
    start = {
      id: event.pointerId, x: event.clientX, y: event.clientY,
      time: event.timeStamp, extent: Math.max(1, surface.offsetHeight), dragging: false,
    }
    // Capture the original icon or label so a stationary tap stays on its own button.
    target.setPointerCapture(event.pointerId)
  }

  function track(event: PointerEvent) {
    if (!start || event.pointerId !== start.id) return 0
    const dx = start.x - event.clientX
    const distance = event.clientY - start.y
    if (!start.dragging) {
      if (Math.max(Math.abs(dx), Math.abs(distance)) < 8) return 0
      suppressClick = true
      // Lock the first direction so a cancelled drag cannot turn into a tap.
      if (distance < Math.abs(dx) * 1.25) {
        start = null
        return 0
      }
      start.dragging = true
      layer.setAttribute(marker, '')
    }
    layer.style.setProperty(property, String(Math.max(0, Math.min(1, distance / start.extent))))
    return distance
  }

  function finish(event: PointerEvent) {
    if (!start || event.pointerId !== start.id) return
    // A fast gesture can deliver just down and up in a busy WebView.
    const distance = event.type === 'pointerup' ? track(event) : 0
    if (!start) return
    const elapsed = event.timeStamp - start.time
    const flick = distance >= 36 && distance >= elapsed * 0.65
    const threshold = Math.min(128, start.extent * 0.22)
    const close = start.dragging && (distance >= threshold || flick)
    reset()
    if (close) dismiss()
  }

  const listeners = new AbortController()
  const { signal } = listeners
  surface.addEventListener('dockhold', () => {
    // The editor now owns this gesture, including a drag downwards out of the dock.
    suppressClick = true
    reset()
  }, { signal })
  surface.addEventListener('pointerdown', down, { signal })
  surface.addEventListener('pointermove', track, { signal })
  surface.addEventListener('pointerup', finish, { signal })
  surface.addEventListener('pointercancel', finish, { signal })
  surface.addEventListener('lostpointercapture', finish, { signal })
  surface.addEventListener('click', event => {
    if (!suppressClick || !event.detail) return
    event.preventDefault()
    event.stopPropagation()
  }, { capture: true, signal })
  return () => {
    listeners.abort()
    reset()
  }
}
