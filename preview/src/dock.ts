// The original gesture moves the lens along the bar. Only a deliberate vertical
// drag moves the dock. A canceled gesture never changes the current platform.
export function allowReposition(dock: HTMLElement) {
  const viewer = document.getElementById('viewer')!
  const host = dock.querySelector<HTMLElement>('[role=tablist]')!
  let start: { id: number; x: number; y: number; top: number; axis: 'x' | 'y' | null } | null = null
  let fraction: number | null = null
  let blockClick = false

  function place() {
    if (fraction === null) return
    const edge = Math.max(7, viewer.clientWidth * 0.018)
    const minTop = (document.getElementById('topsearch')?.offsetTop ?? 36) + 62
    const bottomInset = parseFloat(getComputedStyle(viewer).getPropertyValue('--android-bottom')) || 0
    const maxTop = viewer.clientHeight - dock.offsetHeight - edge - bottomInset
    const top = Math.min(maxTop, Math.max(minTop, viewer.clientHeight * fraction))
    dock.style.top = top + 'px'
    dock.style.bottom = 'auto'
    host.dispatchEvent(new Event('glass-measure'))
  }
  function down(event: PointerEvent) {
    if (!event.isPrimary || event.button !== 0 || start) return
    blockClick = false
    start = { id: event.pointerId, x: event.clientX, y: event.clientY, top: dock.offsetTop, axis: null }
    const button = (event.target as Element).closest('[role=tab]') ?? host
    button.setPointerCapture(event.pointerId)
  }
  function move(event: PointerEvent) {
    if (!start || event.pointerId !== start.id) return
    const dx = event.clientX - start.x
    const dy = event.clientY - start.y
    if (!start.axis && Math.hypot(dx, dy) > 6) start.axis = Math.abs(dy) > Math.abs(dx) ? 'y' : 'x'
    if (start.axis === 'y') {
      event.preventDefault()
      fraction = (start.top + dy) / viewer.clientHeight
      place()
    }
  }
  function up(event: PointerEvent) {
    if (!start || event.pointerId !== start.id) return
    blockClick = !!start.axis
    if (start.axis === 'y') event.preventDefault()
    if (
      event.type === 'pointerup' &&
      start.axis === 'x' &&
      (!host.hasAttribute('data-glass-ready') || matchMedia('(prefers-reduced-motion: reduce)').matches)
    ) {
      const box = host.getBoundingClientRect()
      const count = host.querySelectorAll('[role=tab]').length
      const index = Math.min(
        count - 1,
        Math.max(0, Math.floor((count * (event.clientX - box.left)) / box.width)),
      )
      host.querySelectorAll<HTMLElement>('[role=tab]')[index]?.click()
    }
    start = null
  }
  function suppressClick(event: MouseEvent) {
    if (!blockClick || !event.isTrusted || !event.detail) return
    event.preventDefault()
    event.stopPropagation()
  }
  const resize = new ResizeObserver(place)
  resize.observe(viewer)
  dock.addEventListener('pointerdown', down)
  dock.addEventListener('pointermove', move)
  dock.addEventListener('pointerup', up)
  dock.addEventListener('pointercancel', up)
  dock.addEventListener('click', suppressClick, true)
  return () => {
    resize.disconnect()
    dock.removeEventListener('pointerdown', down)
    dock.removeEventListener('pointermove', move)
    dock.removeEventListener('pointerup', up)
    dock.removeEventListener('pointercancel', up)
    dock.removeEventListener('click', suppressClick, true)
  }
}
