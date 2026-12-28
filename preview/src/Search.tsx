import { useCallback, useEffect, useRef, useState } from 'react'
import { getGlassEngine } from './lib/engine'
import { GlassCard } from './lib/glass-card'
import { Glyph, SeekLens } from './visual'

import { resolveSearch, type SiteSearch } from './platform'
const clamp = (n: number) => Math.max(0, Math.min(1, n))
const noMotion = () => matchMedia('(prefers-reduced-motion: reduce)').matches

// One centred object with a fixed 14px lens inset. Bencho Seek, spring 20.
// Step at 60Hz, interpolate for faster displays and conserve velocity on reversals.
function useWidth(expanded: boolean, root: React.RefObject<HTMLFormElement | null>) {
  const x = useRef(48),
    v = useRef(0)
  useEffect(() => {
    const item = root.current?.querySelector<HTMLElement>('.search-glass')
    if (!item) return
    const goal = expanded ? 240 : 48
    const draw = (width: number) => {
      item.style.width = width.toFixed(3) + 'px'
      item.style.setProperty('--say', String(clamp(((width - 48) / 192 - 0.55) / 0.45)))
      item.dispatchEvent(new Event('glass-measure'))
    }
    const settle = () => {
      x.current = goal
      v.current = 0
      draw(goal)
      return false
    }
    if (noMotion()) {
      settle()
      return
    }
    if (x.current === goal && !v.current) return
    let last = performance.now(),
      budget = 0,
      id = 0
    const advance = () => {
      const now = performance.now()
      budget += Math.min(60, Math.max(0, (now - last) * 0.06))
      last = now
      const step = () => 0.66 * (v.current + (goal - x.current) * 0.112)
      while (budget >= 1) {
        v.current = step()
        x.current += v.current
        budget -= 1
      }
      if (Math.abs(x.current - goal) < 0.02 && Math.abs(v.current) < 0.02) return settle()
      draw(x.current + step() * budget)
      return true
    }
    // Let the renderer measure and refract the new shape in this frame, never one later.
    const engine = getGlassEngine()
    if (engine) return engine.drive(advance)
    function pump() {
      if (advance()) id = requestAnimationFrame(pump)
    }
    id = requestAnimationFrame(pump)
    return () => cancelAnimationFrame(id)
  }, [root, expanded])
}
export function Search({
  site,
  webVideo,
  offline,
}: {
  site: SiteSearch
  webVideo: boolean
  offline: boolean
}) {
  const field = useRef<HTMLInputElement>(null)
  const area = useRef<HTMLFormElement>(null)
  const beat = useRef(0),
    pulse = useRef(0),
    composing = useRef(false),
    lastIme = useRef(-1000)
  const [phase, go] = useState<'closed' | 'press' | 'shown'>('closed')
  const [query, write] = useState('')
  const [busy, typing] = useState(false)
  const show = phase === 'shown',
    idle = phase === 'closed'
  useWidth(show, area)
  const wasFilled = useRef(false)
  const [notice, tell] = useState('')
  const name = site.label,
    phrase = /^[A-Za-z]/.test(name) ? '在 ' + name + ' 搜索' : '在' + name + '搜索',
    has = !!query.trim()
  useEffect(() => {
    if (notice) {
      const id = setTimeout(() => tell(''), 2500)
      return () => clearTimeout(id)
    }
  }, [notice])
  const close = useCallback((focusIcon = false) => {
    window.clearTimeout(beat.current)
    window.clearTimeout(pulse.current)
    wasFilled.current = !!field.current?.value.trim()
    composing.current = false
    lastIme.current = -1000
    typing(false)
    if (document.activeElement === field.current) field.current?.blur()
    write('')
    go('closed')
    if (focusIcon)
      requestAnimationFrame(() => area.current?.querySelector('button')?.focus({ preventScroll: true }))
  }, [])
  const start = useCallback(() => {
    if (!site.search) {
      tell(name + ' 暂未接入站内搜索')
      return
    }
    tell('')
    wasFilled.current = false
    if (!noMotion()) {
      go('press')
      clearTimeout(beat.current)
      beat.current = window.setTimeout(() => go('shown'), 90)
    } else go('shown')
    // Keep the IME activation in the original touch event, including on mobile Safari.
    field.current?.focus({ preventScroll: true })
  }, [site, name])
  useEffect(
    () => () => {
      clearTimeout(beat.current)
      clearTimeout(pulse.current)
    },
    [],
  )
  useEffect(() => {
    function key(e: KeyboardEvent) {
      if (e.isComposing || e.keyCode === 229 || composing.current) return
      if (e.key === 'Escape' && !idle) {
        e.preventDefault()
        close(true)
      }
      if (
        (e.ctrlKey || e.metaKey) &&
        e.key.toLowerCase() === 'k' &&
        !document.querySelector('[role=dialog]')
      ) {
        e.preventDefault()
        if (idle) start()
        else field.current?.select()
      }
    }
    window.addEventListener('keydown', key)
    return () => window.removeEventListener('keydown', key)
  }, [idle, close, start])
  useEffect(() => {
    const a = area.current
    if (!a) return
    function lean(xx: number, yy: number) {
      a!.style.setProperty('--dx', xx + 'px')
      a!.style.setProperty('--dy', yy + 'px')
    }
    const reset = () => lean(0, 0)
    reset()
    if (!idle || noMotion()) return
    function move(e: PointerEvent) {
      if (e.pointerType !== 'mouse' || e.buttons) return
      const r = a!.getBoundingClientRect()
      const x = e.clientX - r.left - r.width / 2,
        y = e.clientY - r.top - r.height / 2
      const dist = Math.hypot(x, y)
      const pull = dist > 0 && dist < 110 ? (4.5 * (1 - dist / 110) ** 1.4) / dist : 0
      lean(x * pull, y * pull)
    }
    document.addEventListener('pointermove', move, { passive: true })
    document.addEventListener('pointerleave', reset)
    return () => {
      document.removeEventListener('pointermove', move)
      document.removeEventListener('pointerleave', reset)
    }
  }, [idle])
  function submit() {
    const term = field.current?.value.trim() || ''
    if (composing.current || performance.now() - lastIme.current < 35) return
    if (!term || idle) {
      if (idle) start()
      else field.current?.focus()
      return
    }
    const url = resolveSearch(site, term)
    if (!url) {
      tell('当前平台无法搜索这个关键词')
      return
    }
    if (offline) {
      close()
      tell('离线预览，未向 ' + name + ' 发送搜索词')
      return
    }
    const link = document.createElement('a')
    link.href = url.href
    link.target = '_blank'
    link.rel = 'noopener noreferrer'
    link.referrerPolicy = 'no-referrer'
    document.body.append(link)
    link.click()
    link.remove()
    close()
  }
  const tap = useRef<{ x: number; y: number; id: number } | null>(null)
  const handled = useRef(-Infinity)
  function activate() {
    if (idle) start()
    else if (has) submit()
    else close()
  }
  return (
    <form
      id="topsearch"
      ref={area}
      role="search"
      aria-label={phrase}
      autoComplete="off"
      data-phase={phase}
      data-ink={busy}
      data-hide-hint={idle && wasFilled.current}
      onSubmit={(e) => {
        e.preventDefault()
        submit()
      }}
      onBlur={(e) => {
        if (e.relatedTarget && e.currentTarget.contains(e.relatedTarget as Node)) return
        if (!field.current?.value.trim() && !composing.current) {
          clearTimeout(beat.current)
          go('closed')
          write('')
        }
      }}
    >
      <GlassCard
        surface="clear"
        adaptive={false}
        live={webVideo}
        className="search-glass rounded-[18px]"
        tint={0.08}
        blur={1}
        tintAmount="clear"
      >
        <button
          type="button"
          className="seek-action"
          aria-label={idle ? phrase : has ? '用 ' + name + ' 搜索' : '收起搜索'}
          tabIndex={idle ? 0 : -1}
          aria-expanded={!idle}
          aria-controls="keyword"
          onMouseDown={(e) => e.preventDefault()}
          onPointerDown={(e) => {
            if (e.pointerType === 'touch' && e.isPrimary)
              tap.current = { x: e.clientX, y: e.clientY, id: e.pointerId }
          }}
          onPointerCancel={() => {
            tap.current = null
          }}
          onPointerUp={(e) => {
            const t = tap.current
            tap.current = null
            if (!t || e.pointerId !== t.id || Math.hypot(e.clientX - t.x, e.clientY - t.y) > 10) return
            // Chrome can omit a synthetic click immediately after moving the floating dock.
            e.preventDefault()
            handled.current = performance.now()
            activate()
          }}
          onClick={(e) => {
            if (e.detail && performance.now() - handled.current < 500) return
            activate()
          }}
        >
          <SeekLens />
        </button>
        <input
          ref={field}
          type="search"
          id="keyword"
          inputMode="search"
          enterKeyHint="search"
          autoComplete="off"
          spellCheck="false"
          autoCorrect="off"
          autoCapitalize="none"
          maxLength={180}
          aria-label={phrase}
          tabIndex={idle ? -1 : 0}
          placeholder={phrase}
          value={query}
          onCompositionStart={() => {
            composing.current = true
          }}
          onCompositionEnd={() => {
            composing.current = false
            lastIme.current = performance.now()
          }}
          onKeyDown={(e) => {
            if (
              e.key === 'Enter' &&
              (e.nativeEvent.isComposing || e.nativeEvent.keyCode === 229 || composing.current)
            )
              return
            if (e.key === 'Enter') {
              e.preventDefault()
              submit()
            }
          }}
          onChange={(e) => {
            write(e.target.value)
            typing(true)
            clearTimeout(pulse.current)
            pulse.current = window.setTimeout(() => typing(false), 340)
          }}
        />
        {show && has && (
          <button
            type="submit"
            aria-label={'提交到 ' + name}
            className="send"
            onMouseDown={(e) => e.preventDefault()}
          >
            <span>
              <Glyph name="go" size={18} />
            </span>
          </button>
        )}
      </GlassCard>
      {notice && (
        <div className="notice" role="status">
          {notice}
        </div>
      )}
    </form>
  )
}
