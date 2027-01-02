const STORAGE_KEY = 'chuan.dockPlatforms.v1'
export const SLOT = 52
const EDGE = 12
const HOLD_MS = 420

/** null means no preference yet. [] explicitly hides the reader dock. */
export function readDockOrder(defaults: readonly string[], examples: readonly string[]): string[] {
  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? 'null')
    if (Array.isArray(saved) && saved.every(id => typeof id === 'string')) {
      const known = new Set([...defaults, ...examples])
      const valid = [...new Set<string>(saved.filter(id => known.has(id)))]
      if (valid.length || !saved.length) return valid
    }
  } catch { /* Malformed or unavailable storage. */ }
  return [...defaults]
}

export function saveDockOrder(order: readonly string[]): boolean {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(order))
    return true
  } catch { return false }
}

export function placeShortcut(order: readonly string[], id: string, slot: number) {
  const next = order.filter(value => value !== id)
  next.splice(Math.max(0, slot), 0, id)
  return next
}

export type HeldIcon = { id: string; fromDock: boolean; slot: number | null; carrying: boolean }
type Point = { x: number; y: number }
type Bounds = Pick<DOMRect, 'left' | 'top' | 'width' | 'height'>

// Leave normal finger tremor on the original tile. Once moving, ease from
// the actual grip (including off-centre presses) to the 48px drag position.
const GRIP_SLOP = 4
export function carryPose(source: Bounds, grip: Point, point: Point, travel: number) {
  const t = Math.max(0, Math.min(1, (travel - GRIP_SLOP) / 48))
  const mix = t * t * (3 - 2 * t)
  const dx = point.x - grip.x, dy = point.y - grip.y
  const follow = 1 - Math.min(1, GRIP_SLOP / Math.max(1, Math.hypot(dx, dy)))
  const blend = (a: number, b: number) => a + (b - a) * mix
  return {
    x: blend(source.left + dx * follow, point.x - 24),
    y: blend(source.top + dy * follow, point.y - 42),
    width: blend(source.width, 48),
    height: blend(source.height, 48),
  }
}

export function dropSlot(point: Point, bar: Pick<DOMRect, 'left' | 'width' | 'top' | 'height'>,
  viewport: number, scroll: number, count: number) {
  const width = Math.min(SLOT * count + 6, viewport - EDGE * 2)
  const dx = point.x - bar.left - bar.width / 2
  const dy = point.y - bar.top - bar.height / 2
  if (Math.abs(dx) > Math.max(width, bar.width) / 2 + EDGE || Math.abs(dy) > bar.height / 2 + EDGE) return null
  return Math.max(0, Math.min(count - 1, Math.floor((dx + width / 2 - 3 + scroll) / SLOT)))
}

type Press = Point & {
  pointer: number
  source: HTMLElement
  id: string
  fromDock: boolean
  scroll: number
  mode: 'pending' | 'scroll' | 'hold'
  tile?: Bounds
  travel: number
}

/** The sheet and carousel own short swipes. Only the stationary hold claims their pointer. */
export function attachDockEditor(root: HTMLElement, order: readonly string[],
  show: (icon: HeldIcon | null) => void, commit: (next: string[]) => void) {
  const bar = root.querySelector<HTMLElement>('.platform-dock-preview')!
  const track = root.querySelector<HTMLElement>('.dock-track')!
  const listeners = new AbortController()
  const { signal } = listeners
  const capture = { signal, capture: true }
  let press: Press | null = null
  let point: Point
  let held: HeldIcon | null = null
  let timer = 0
  let frame = 0
  let lastTime = 0
  let suppressClick = false

  function clear() {
    clearTimeout(timer)
    cancelAnimationFrame(frame)
    frame = 0
    press = null
    if (held) {
      bar.style.removeProperty('--contact-x')
      for (const name of ['--lift-x', '--lift-y', '--lift-width', '--lift-height']) root.style.removeProperty(name)
      show(null)
    }
    held = null
  }

  function update() {
    if (press?.mode !== 'hold') return
    const { id, fromDock } = press
    if (!fromDock) {
      press.travel = Math.max(press.travel, Math.hypot(point.x - press.x, point.y - press.y))
      if (press.travel <= GRIP_SLOP) {
        if (!held) {
          held = { id, fromDock, slot: null, carrying: false }
          show(held)
        }
        return
      }
      // Read once at handoff, even if the lift animation is only partway through.
      press.tile ??= press.source.querySelector('.carousel-tile')!.getBoundingClientRect()
    }
    const box = root.getBoundingClientRect()
    const count = order.length + Number(!order.includes(id))
    const bounds = bar.getBoundingClientRect()
    const slot = dropSlot(point, bounds, box.width, track.scrollLeft, count)
    const pose = press.tile && slot === null && press.travel < GRIP_SLOP + 48
      ? carryPose(press.tile, press, point, press.travel)
      : { x: point.x - 24, y: point.y - 42, width: 48, height: 48 }
    const x = Math.min(box.width - pose.width, Math.max(0, pose.x - box.left))
    const y = Math.min(box.height - pose.height, Math.max(0, pose.y - box.top))
    root.style.setProperty('--lift-x', x + 'px')
    root.style.setProperty('--lift-y', y + 'px')
    root.style.setProperty('--lift-width', pose.width + 'px')
    root.style.setProperty('--lift-height', pose.height + 'px')
    // Measure from the centre so adding a slot can widen the dock without shifting the highlight.
    if (slot !== null) bar.style.setProperty('--contact-x', (x + 24 + box.left - bounds.left - bounds.width / 2) + 'px')
    else if (held?.slot != null) bar.style.removeProperty('--contact-x')
    if (!held?.carrying || held.slot !== slot) {
      held = { id, fromDock, slot, carrying: true }
      show(held)
    }
    // Edge scrolling only needs a frame loop while the pointer is over the dock.
    if (slot !== null && !frame) {
      lastTime = performance.now()
      frame = requestAnimationFrame(tick)
    }
  }

  function tick(now: number) {
    if (held?.slot == null) { frame = 0; return }
    if (track.scrollWidth > track.clientWidth) {
      const rect = bar.getBoundingClientRect()
      const edge = SLOT * .55
      const dx = point.x < rect.left + edge ? point.x - rect.left - edge : Math.max(0, point.x - rect.right + edge)
      if (dx) {
        track.scrollLeft += Math.max(-edge, Math.min(edge, dx)) * .012 * Math.min(50, now - lastTime)
        update()
      }
    }
    lastTime = now
    frame = requestAnimationFrame(tick)
  }

  function claim() {
    if (!press || press.mode !== 'pending') return
    press.mode = 'hold'
    press.x = point.x
    press.y = point.y
    suppressClick = true
    press.source.dispatchEvent(new Event('dockhold', { bubbles: true }))
    // Keep ownership even if the old slot is re-ordered or its minus button disappears.
    try { root.setPointerCapture(press.pointer) } catch { clear(); return }
    update()
  }

  function down(event: PointerEvent) {
    if (press) { clear(); return }
    suppressClick = false
    if (!event.isPrimary || event.button !== 0 || !(event.target instanceof Element)) return
    if (!root.contains(event.target) || event.target.closest('.shortcut-remove')) return
    const source = event.target.closest<HTMLElement>('[data-shortcut]')
    if (!source || source.hidden) return
    point = { x: event.clientX, y: event.clientY }
    press = {
      ...point, pointer: event.pointerId, source, id: source.dataset.shortcut!,
      fromDock: bar.contains(source), scroll: track.scrollLeft, mode: 'pending', travel: 0,
    }
    timer = window.setTimeout(claim, HOLD_MS)
  }

  function move(event: PointerEvent) {
    if (press?.pointer !== event.pointerId) return
    point = { x: event.clientX, y: event.clientY }
    const dx = point.x - press.x
    const dy = point.y - press.y
    if (press.mode === 'pending') {
      if (Math.hypot(dx, dy) < 8) return
      if (!press.fromDock || Math.abs(dy) >= Math.abs(dx) || track.scrollWidth <= track.clientWidth) return clear()
      press.mode = 'scroll'
      clearTimeout(timer)
      suppressClick = true
      press.source.dispatchEvent(new Event('dockhold', { bubbles: true }))
    }
    event.preventDefault()
    event.stopPropagation()
    if (press.mode === 'scroll') track.scrollLeft = press.scroll - dx
    else update()
  }

  function finish(event: PointerEvent) {
    if (press?.pointer !== event.pointerId) return
    if (event.type === 'lostpointercapture' && press.mode === 'hold' && event.target !== root) return
    if (event.type !== 'pointerup' || press.mode !== 'hold') return clear()
    move(event)
    const end = held
    clear()
    if (!end) return
    if (end.slot !== null) commit(placeShortcut(order, end.id, end.slot))
    else if (end.fromDock) commit(order.filter(id => id !== end.id))
  }

  window.addEventListener('pointerdown', down, capture)
  window.addEventListener('pointermove', move, { ...capture, passive: false })
  for (const type of ['pointerup', 'pointercancel', 'lostpointercapture'] as const) {
    window.addEventListener(type, finish, capture)
  }
  window.addEventListener('blur', clear, { signal })
  window.addEventListener('resize', clear, { signal })
  document.addEventListener('visibilitychange', clear, { signal })
  window.addEventListener('keydown', event => {
    if (event.key !== 'Escape' || !press) return
    event.preventDefault()
    clear()
  }, capture)
  root.addEventListener('click', event => {
    if (!suppressClick || !event.detail) return
    event.preventDefault()
    event.stopPropagation()
  }, capture)
  root.addEventListener('contextmenu', event => event.preventDefault(), { signal })
  root.addEventListener('dragstart', event => event.preventDefault(), { signal })
  return () => {
    listeners.abort()
    clear()
  }
}
