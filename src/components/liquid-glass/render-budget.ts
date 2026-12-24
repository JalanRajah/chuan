// Chuan-specific scheduling around the upstream glass shaders.
export function springSeconds(elapsedMs: number) {
  // The springs use the exact damped solution. A missed refresh should still
  // advance them, but resuming a background WebView must not skip the animation.
  return Math.min(Math.max(0, elapsedMs), 1000 / 15) / 1000
}

export function glassBudget() {
  let previous: number | undefined
  let slow = 0
  let limited = false
  return {
    sample(now: number) {
      const gap = previous === undefined ? 0 : now - previous
      previous = now
      // Ignore pauses between gestures and isolated layout / shader compilation stalls.
      slow = gap >= 30 && gap <= 120 ? slow + 1 : 0
      if (slow >= 3) limited = true
      return limited ? 1.25 : 2
    },
    reset() {
      previous = undefined
      slow = 0
      limited = false
    },
  }
}

// Only for an ordered vertical stack of non-overlapping, normal-flow rows.
// Read actual layout so newly decoded photos and wrapped captions are respected.
export function rowsInGlass<T extends { getBoundingClientRect(): { top: number; bottom: number } }>(
  rows: ArrayLike<T>,
  region: { top: number; bottom: number },
) {
  let start = 0
  let end = rows.length
  while (start < end) {
    const mid = Math.floor((start + end) / 2)
    if (rows[mid].getBoundingClientRect().bottom <= region.top) start = mid + 1
    else end = mid
  }
  const visible: T[] = []
  for (let i = start; i < rows.length; i++) {
    if (rows[i].getBoundingClientRect().top >= region.bottom) break
    visible.push(rows[i])
  }
  return visible
}
