// X owns navigation and rendering. Only animate a confirmed change of selected home tab.
function watchXHome() {
  if (!window.KeyframeEffect || !('pseudoElement' in KeyframeEffect.prototype)) return
  const reduced = matchMedia('(prefers-reduced-motion: reduce)')
  const timing = { duration: 340, easing: 'cubic-bezier(.24,.1,.24,1)' }
  let marker, slide

  function cancel() {
    marker?.animation.cancel()
    slide?.cancel()
    marker = slide = undefined
  }

  function move(previous, next, column) {
    const from = previous.getBoundingClientRect(), to = next.getBoundingClientRect()
    if (!from.width || !to.width || from.left === to.left) return
    // A quick second tap should start where the underline is now.
    const remaining = marker?.tab === previous
      ? 1 - (marker.animation.effect.getComputedTiming().progress ?? 1) : 0
    const distance = from.left - to.left + remaining * (marker?.distance ?? 0)
    const width = from.width - to.width + remaining * (marker?.width ?? 0)
    cancel()
    const animation = next.animate([
      { transform: `translateX(${distance}px) scaleX(${1 + width / to.width})` },
      { transform: 'none' }
    ], { ...timing, pseudoElement: '::after' })
    marker = { tab: next, animation, distance, width }
    animation.onfinish = () => { if (marker?.animation === animation) marker = undefined }

    // The site reuses one virtual list. Give it a short directional entrance
    // without copying a previous feed, moving the header or changing scrollTop.
    const feed = column.querySelector('[role="tabpanel"]:not([hidden], [aria-hidden="true"]), section[role="region"]')
    if (!feed || feed.contains(next) || feed.closest('article,[role="dialog"]') ||
        feed.getAnimations().some(a => a.playState === 'running')) return
    const shift = Math.sign(to.left - from.left) * Math.min(40, column.clientWidth * .1)
    slide = feed.animate([{ translate: shift + 'px' }, { translate: '0px' }], timing)
    slide.onfinish = event => { if (event.target === slide) slide = undefined }
  }

  const observer = new MutationObserver(changes => {
    if (document.hidden || reduced.matches || document.fullscreenElement) return
    const previous = changes.find(({ oldValue, target }) =>
      oldValue === 'true' && target.matches('[role="tab"]:not([aria-selected="true"])'))?.target
    const bar = previous?.closest('[role="tablist"]')
    const column = bar?.closest('[data-testid="primaryColumn"]')
    if (!column || bar.closest('article,aside,[role="dialog"],[aria-modal="true"]') ||
        document.querySelector('input[type="password"],[aria-modal="true"],[role="dialog"]')) return
    const next = bar.querySelector('[role="tab"][aria-selected="true"]')
    if (next) move(previous, next, column)
  })
  observer.observe(document, { subtree: true, attributeFilter: ['aria-selected'], attributeOldValue: true })
  reduced.addEventListener('change', cancel)
  return () => {
    observer.disconnect()
    reduced.removeEventListener('change', cancel)
    cancel()
  }
}
