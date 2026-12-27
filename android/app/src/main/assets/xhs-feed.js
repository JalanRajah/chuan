// Keep the site's note nodes, links, lazy images and loading sentinel in place.
function installXhsFeed() {
  const root = '.feeds-page .feeds-container'
  const feed = root + '[data-chuan-feed]'
  const card = feed + ' > .note-item'
  const gap = 4
  const css = `
    .feeds-page:has(.feeds-container[data-chuan-feed]) {
      box-sizing: border-box; padding-inline: ${gap}px !important;
      background: #f7f7f8;
    }
    ${feed} {
      position: relative; width: 100% !important; margin: ${gap}px 0 0 !important;
      /* Preserve any additional scroll range reserved by the site's virtual list. */
      min-height: var(--chuan-feed-height, 0px) !important;
    }
    ${card} {
      box-sizing: border-box; position: absolute !important; inset: 0 auto auto 0 !important;
      width: calc((100% - ${gap}px) / 2) !important; height: auto !important;
      margin: 0 !important; padding: 0 !important;
      transform: var(--chuan-place) !important; transition: none !important;
      background: #fff; border-radius: 4px; overflow: hidden;
    }
    ${card} .xhs-note-cover-wrapper, ${card} .cover {
      display: block !important; width: 100% !important; height: auto !important;
      padding: 0 !important; border-radius: 0 !important;
    }
    ${card} .cover:not(:has(img)) { aspect-ratio: var(--chuan-ratio, 3/4); }
    ${card} .cover > img {
      display: block !important; position: static !important;
      width: 100% !important; height: auto !important;
      aspect-ratio: auto var(--chuan-ratio, 3/4) !important; object-fit: contain !important;
    }
    ${card} .footer {
      display: flex; flex-direction: column; gap: 7px;
      height: auto !important; min-height: 0 !important; padding: 8px 10px 10px !important;
    }
    ${card} .footer .title {
      display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical;
      height: auto !important; margin: 0 !important; overflow: hidden; overflow-wrap: anywhere;
      font-size: 14px; font-weight: 500; line-height: 1.5; color: #262626;
    }
    ${card} .footer .author-wrapper {
      display: flex; align-items: center; justify-content: space-between; gap: 6px;
      min-width: 0; font-size: 12px; color: #757575;
    }
    ${card} .footer .author-wrapper:not(:has(.name:not(:empty), .author img, .count:not(:empty))) {
      display: none;
    }
    ${card} .footer .author-wrapper .like-wrapper { margin-left: auto; }
    ${card} .footer .author { min-width: 0; margin: 0; }
    ${card} .author .name {
      white-space: nowrap; text-overflow: ellipsis; overflow: hidden; color: inherit;
    }
    ${card} .avatar-container, ${card} .author-avatar {
      width: 18px !important; height: 18px !important; flex: none;
    }
    /* A read-only count. The reader's action guard stays in force. */
    ${card} .footer .author-wrapper .like-wrapper:has(.count:not(:empty)) {
      display: inline-flex !important; align-items: center; flex: none; color: inherit;
    }
    ${card} .author-wrapper *, ${card} .author-wrapper { pointer-events: none !important; }
    @media (prefers-color-scheme: dark) {
      .feeds-page:has(.feeds-container[data-chuan-feed]) { background: #111318; }
      ${card} { background: #1c1d21; }
      ${card} .footer .title { color: #f4f4f5; }
      ${card} .footer .author-wrapper { color: #bdbfc4; }
    }`

  let container
  let notes = []
  const heights = new Map()
  let columnWidth = 0
  // The mobile site recycles a small window of notes. Keep only numeric
  // column offsets for nearby indices, never detached elements or post data.
  const starts = new Map()

  function initialOffsets() {
    const first = Number(notes[0]?.dataset.index)
    if (!(first > 0)) return [0, 0]
    if (starts.has(first)) return starts.get(first).slice()
    // On a deep restore the previous window may never have been mounted.
    const offsets = []
    for (const note of notes) {
      const transform = note.style.transform
      if (!transform || transform === 'none') continue
      // Percentage or variable-based transforms have no standalone pixel matrix.
      try {
        const { m41: x, m42: y } = new DOMMatrixReadOnly(transform)
        offsets[x > 0 ? 1 : 0] ??= Math.max(0, y)
      } catch {
        continue
      }
      if (offsets[0] != null && offsets[1] != null) break
    }
    return [offsets[0] ?? offsets[1] ?? 0, offsets[1] ?? offsets[0] ?? 0]
  }

  function place() {
    if (!notes.length) return
    const ends = initialOffsets()
    for (const note of notes) {
      const height = heights.get(note)
      if (!height) continue
      const index = Number(note.dataset.index)
      if (Number.isInteger(index)) starts.set(index, ends.slice())
      const column = ends[0] <= ends[1] ? 0 : 1
      const x = column ? 'calc(100% + ' + gap + 'px)' : '0px'
      const pos = 'translate(' + x + ', ' + ends[column] + 'px)'
      if (note.style.getPropertyValue('--chuan-place') !== pos) {
        note.style.setProperty('--chuan-place', pos)
      }
      ends[column] += height + gap
    }
    while (starts.size > 256) starts.delete(starts.keys().next().value)
    const bottom = Math.max(...ends)
    if (bottom) container.style.setProperty('--chuan-feed-height', bottom + 'px')
  }

  // Natural image sizes, font loading and width changes all resize cards.
  // Translate only; placement never changes the dimensions being observed.
  const sizes = new ResizeObserver(entries => {
    for (const entry of entries) {
      const width = entry.borderBoxSize?.[0]?.inlineSize ?? entry.target.offsetWidth
      if (width && width !== columnWidth) {
        starts.clear()
        columnWidth = width
      }
      const height = entry.borderBoxSize?.[0]?.blockSize ?? entry.target.offsetHeight
      if (heights.has(entry.target)) heights.set(entry.target, height)
    }
    place()
  })

  function remove(note) {
    sizes.unobserve(note)
    heights.delete(note)
    note.style.removeProperty('--chuan-ratio')
    note.style.removeProperty('--chuan-place')
  }

  function clear() {
    notes.forEach(remove)
    starts.clear()
    notes = []
    container?.removeAttribute('data-chuan-feed')
    container?.style.removeProperty('--chuan-feed-height')
    container = null
  }

  function sync() {
    if (!container?.isConnected) {
      if (container) clear()
      container = document.querySelector(root)
    }
    if (!container) return
    const cards = Array.from(container.children).filter(node => node.matches('.note-item'))
    if (!cards.length) return clear()
    const live = new Set(cards)
    for (const note of notes) if (!live.has(note)) remove(note)
    notes = cards
    container.toggleAttribute('data-chuan-feed', true)
    let added = false
    for (const note of notes) {
      // Reserve space until the browser can use the cover's intrinsic ratio.
      const width = Number(note.dataset.width)
      const height = Number(note.dataset.height)
      const ratio = width > 0 && height > 0 ? width + '/' + height : '3/4'
      if (note.style.getPropertyValue('--chuan-ratio') !== ratio) {
        note.style.setProperty('--chuan-ratio', ratio)
      }
      if (!heights.has(note)) {
        added = true
        heights.set(note, 0)
        sizes.observe(note)
      }
    }
    // New cards get their first measurements together before the next paint.
    if (!added) place()
  }

  const changes = new MutationObserver(records => {
    if (!container?.isConnected || records.some(r => r.target === container ||
        (r.type === 'attributes' && r.target.parentElement === container))) sync()
  })
  let enabled = false
  function setEnabled(value) {
    if (enabled === value) return
    enabled = value
    if (enabled) {
      changes.observe(document, {
        childList: true, subtree: true, attributeFilter: ['data-width', 'data-height', 'data-index']
      })
      sync()
    } else {
      changes.disconnect()
      clear()
    }
  }
  return { css, setEnabled }
}
