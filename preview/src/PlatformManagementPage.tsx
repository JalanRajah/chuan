import { type RefObject, useCallback, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { attachDockEditor, placeShortcut, saveDockOrder, SLOT, type HeldIcon } from './dockEditor'
import examples from './fixtures/carousel/examples.json'
import type { StartPageOption } from './StartPagePicker'
import { PlatformAccounts } from './PlatformAccounts'
import type { SelectAccount, AccountBook } from './previewAccounts'
import { PlatformSearch } from './PlatformSearch'
import { PlatformGlass } from './PlatformGlass'
import { focusAngle, measureRing, snapAngle } from './platformRing'

type Platforms = readonly StartPageOption[]
type CarouselItem = Pick<StartPageOption, 'icon' | 'label'> & { value: string }

// Display-only marks have no platform IDs, actions, account state, or destinations.
const samples: CarouselItem[] = examples.map(({ label, path, tile, scale }) => ({
  value: 'sample-' + label,
  label: label + '（示例）',
  icon: (
    <svg viewBox="0 0 24 24" aria-hidden="true">
      <rect width="24" height="24" rx="5.76" fill={tile} />
      <path d={path} transform={`translate(12 12) scale(${scale}) translate(-12 -12)`} fill="white" />
    </svg>
  ),
}))

export const sampleIds = samples.map(item => item.value)

type Props = {
  active: boolean
  accounts: AccountBook
  onAccount: SelectAccount
  platforms: Platforms
  current: StartPageOption
  order: readonly string[]
  onChange: (order: string[]) => void
}

export function PlatformManagementPage({ active, accounts, onAccount, platforms, current, order, onChange }: Props) {
  const carousel = useMemo(() => [...platforms, ...samples], [platforms])
  const byId = useMemo(() => new Map(carousel.map(item => [item.value, item])), [carousel])
  const root = useRef<HTMLDivElement>(null)
  const catalog = useRef<HTMLDivElement>(null)
  const locate = useRef<((id: string) => void) | null>(null)
  const [held, setHeld] = useState<HeldIcon | null>(null)
  const [volatile, setVolatile] = useState(false)
  const commit = useCallback((next: string[]) => {
    if (next.length === order.length && next.every((id, i) => id === order[i])) return
    setVolatile(!saveDockOrder(next))
    onChange(next)
  }, [order, onChange])
  useLayoutEffect(() => {
    if (active && root.current) return attachDockEditor(root.current, order, setHeld, commit)
  }, [active, order, commit])

  if (!platforms.length) return null
  const inside = held?.slot != null
  const removing = held?.fromDock && !inside
  const slots = held?.slot != null ? placeShortcut(order, held.id, held.slot) : order
  function hint() {
    if (!held) return volatile ? '当前浏览器未能保存，调整仅本次有效' : '长按拖入或排序，拖出即可移除'
    if (removing) return '松手移除'
    if (!inside) return '拖至上方底栏'
    if (order.includes(held.id)) return '松手放置'
    return sampleIds.includes(held.id) ? '松手添加示例，仅在此页显示' : '松手添加'
  }

  return (
    <div className="platform-editor" ref={root} data-lifting={held ? '' : undefined}
      data-picking={held && !held.carrying ? '' : undefined}>
      <PlatformSearch items={carousel} order={order} onLocate={id => {
        if (catalog.current) catalog.current.scrollTop = 0
        locate.current?.(id)
      }} />
      <div className="platform-catalog" ref={catalog}>
        <div className="platform-dock-preview" data-glass-host="" role="group" aria-label={`底栏预览，当前平台${current.label}`}
          data-receiving={inside || undefined} style={{ width: order.length ? slots.length * SLOT + 6 : 166 }}>
          <PlatformGlass disabled={!active} live={active && inside} />
          <div className="dock-track">
            {slots.length === 0 ? <span className="empty-dock">拖到这里添加</span> : (
              <div className="dock-track-inner" style={{ width: slots.length * SLOT }}>
                {slots.map((id, index) => {
                  const item = byId.get(id)!
                  const lifting = held?.id === id && (held.fromDock || inside)
                  return (
                    <div key={id} className="dock-shortcut" data-shortcut={id} data-current={id === current.value}
                      data-lifted={lifting || undefined} style={{ transform: `translateX(${index * SLOT}px)`, width: SLOT }}>
                      {item.icon}
                      {!held?.carrying && <button className="shortcut-remove" type="button" aria-label={`从底栏移除 ${item.label}`}
                        aria-keyshortcuts="ArrowLeft ArrowRight" onKeyDown={event => {
                          if (event.key !== 'ArrowLeft' && event.key !== 'ArrowRight') return
                          event.preventDefault()
                          commit(placeShortcut(order, id, index + (event.key === 'ArrowLeft' ? -1 : 1)))
                        }}
                        onClick={() => commit(order.filter(value => value !== id))}>
                        <span className="minus-mark" aria-hidden="true" />
                      </button>}
                    </div>
                  )
                })}
              </div>
            )}
          </div>
        </div>
        <CircularCarousel items={carousel} locate={locate} lifted={held && !held.fromDock ? held.id : null}
          add={id => { if (!order.includes(id)) commit([...order, id]) }} />
        <div className="dock-edit-hint" data-removing={removing || undefined} role="status">{hint()}</div>
        <PlatformAccounts active={active} accounts={accounts} onAccount={onAccount} platforms={platforms} />
      </div>
      {held && <div className="lifted-shortcut" hidden={!held.carrying} data-from-dock={held.fromDock || undefined}
        data-glass-skip={inside ? undefined : ''} aria-hidden="true">
        {byId.get(held.id)?.icon}
        {removing && <span className="minus-mark" />}
      </div>}
    </div>
  )
}

/**
 * Chuan adaptation of React Bits CircularCarousel-TS-TW (orbit).
 * Copyright (c) 2026 David Haz. See ../LICENSES.txt.
 * https://reactbits.dev/c/components/circular-carousel
 *
 * Local app icons replace photos. Only manual input schedules motion. The
 * demo's intro, autoplay, hover parallax and background frame loop are omitted.
 */
const SPRING = 210
const DRAG_THRESHOLD = 8
type Press = {
  id: number
  x: number
  y: number
  angle: number
  moved: boolean
  samples: { time: number; angle: number }[]
}

function CircularCarousel({ items, lifted, add, locate }: {
  locate: RefObject<((id: string) => void) | null>
  items: readonly CarouselItem[]; lifted: string | null; add: (id: string) => void
}) {
  const rootRef = useRef<HTMLDivElement>(null)
  const [front, setFront] = useState(0)

  useLayoutEffect(() => {
    const root = rootRef.current!
    const cards = Array.from(root.querySelectorAll<HTMLButtonElement>('[data-cc-index]'))
    const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)')
    const listeners = new AbortController()
    const { signal } = listeners
    const count = cards.length
    let layout: ReturnType<typeof measureRing>
    let frame = 0
    let pendingFocus: HTMLButtonElement | null = null
    let lastTime = 0
    let press: Press | null = null
    const state = { angle: 0, velocity: 0, target: 0 }
    const indexAt = (angle: number) => (Math.round(-angle / layout.step) % count + count) % count

    function render() {
      cards.forEach((card, i) => {
        const { x, y, depth, scale, yaw, camera, opacity } = layout.project(i * layout.step + state.angle)
        card.hidden = opacity === 0
        if (card.hidden) return
        card.style.transform = `translate(-50%, -50%) translate3d(${x}px, ${y}px, 0) perspective(${camera}px) scale(${scale}) rotateX(-4deg) rotateY(${yaw}deg)`
        card.style.zIndex = String(Math.round((depth + 1) * 1000))
        card.style.opacity = String(opacity)
        card.style.setProperty('--front-shadow', String(.13 * Math.max(0, depth) ** (count >= 8 ? 32 : 8)))
      })
      if (pendingFocus && !pendingFocus.hidden) {
        if (document.activeElement === root) pendingFocus.focus({ preventScroll: true })
        pendingFocus = null
      }
    }

    function measure() {
      const { width, height } = root.getBoundingClientRect()
      layout = measureRing(count, width, height)
      root.style.setProperty('--icon-size', layout.size + 'px')
      render()
    }

    function stop() {
      cancelAnimationFrame(frame)
      frame = 0
      state.velocity = 0
    }

    function settle() {
      stop()
      state.angle = state.target = state.target % 360
      render()
    }

    // React Bits' critically damped spring. Substeps keep quick releases stable
    // when WebView delivers frames unevenly.
    function advance(now: number) {
      let remaining = Math.min(Math.max(0, now - lastTime) / 1000, .064)
      lastTime = now
      const damping = 2 * Math.sqrt(SPRING)
      while (remaining > 0) {
        const h = Math.min(remaining, 1 / 240)
        const accel = SPRING * (state.target - state.angle) - damping * state.velocity
        state.velocity += accel * h
        state.angle += state.velocity * h
        remaining -= h
      }
      if (reduced?.matches || (Math.abs(state.target - state.angle) < .04 && Math.abs(state.velocity) < .5)) {
        settle()
        return
      }
      render()
      frame = requestAnimationFrame(advance)
    }

    function alignTo(target: number) {
      stop()
      state.target = target
      setFront(indexAt(target))
      if (reduced?.matches || state.angle === target) return settle()
      lastTime = performance.now()
      frame = requestAnimationFrame(advance)
    }

    function down(event: PointerEvent) {
      if (count < 2 || !event.isPrimary || event.button !== 0) return
      press = {
        id: event.pointerId, x: event.clientX, y: event.clientY, angle: state.angle, moved: false,
        samples: [{ time: event.timeStamp, angle: state.angle }],
      }
      // The sheet captures the original target on pointerdown so taps,
      // horizontal rotation and a downward sheet pull share one pointer.
    }

    function move(event: PointerEvent) {
      if (!press || press.id !== event.pointerId) return
      const delta = event.clientX - press.x
      const cross = event.clientY - press.y
      if (!press.moved) {
        if (Math.max(Math.abs(delta), Math.abs(cross)) < DRAG_THRESHOLD) return
        if (Math.abs(cross) >= Math.abs(delta) * 1.25) {
          press = null
          return
        }
        stop()
        press.angle = state.angle
        press.moved = true
        root.toggleAttribute('data-dragging', true)
      }
      state.angle = press.angle + delta * layout.perPixel
      press.samples.push({ time: event.timeStamp, angle: state.angle })
      while (press.samples.length > 2 && event.timeStamp - press.samples[0].time > 110) press.samples.shift()
      render()
    }

    function release(event: PointerEvent) {
      if (!press || press.id !== event.pointerId) return
      const cancelled = event.type !== 'pointerup'
      if (!cancelled) move(event)
      const previous = press
      press = null
      if (!previous?.moved) return
      root.removeAttribute('data-dragging')
      if (cancelled) return alignTo(snapAngle(previous.angle, 0, layout.step))
      const { samples } = previous
      const first = samples[0]
      const last = samples[samples.length - 1]
      const span = (last.time - first.time) / 1000
      const velocity = span > .008 ? (last.angle - first.angle) / span : 0
      alignTo(snapAngle(state.angle, velocity, layout.step))
    }

    function key(event: KeyboardEvent) {
      let target = state.target
      if (event.key === 'ArrowRight') target -= layout.step
      else if (event.key === 'ArrowLeft') target += layout.step
      else if (event.key === 'Home') target = focusAngle(state.angle, 0, layout.step)
      else if (event.key === 'End') target = focusAngle(state.angle, count - 1, layout.step)
      else return
      event.preventDefault()
      alignTo(target)
      const next = cards[indexAt(target)]
      pendingFocus = next.hidden ? next : null
      const focusTarget = pendingFocus ? root : next
      focusTarget.focus({ preventScroll: true })
    }

    measure()
    locate.current = id => {
      const index = items.findIndex(item => item.value === id)
      if (index >= 0) alignTo(focusAngle(state.angle, index, layout.step))
    }
    const observer = new ResizeObserver(measure)
    observer.observe(root)
    cards.forEach((card, index) => {
      card.addEventListener('click', () => alignTo(focusAngle(state.angle, index, layout.step)), { signal })
    })
    root.addEventListener('keydown', key, { signal })
    root.addEventListener('dockhold', () => { press = null }, { signal })
    root.addEventListener('pointerdown', down, { signal })
    root.addEventListener('pointermove', move, { signal })
    root.addEventListener('pointerup', release, { signal })
    root.addEventListener('pointercancel', release, { signal })
    root.addEventListener('lostpointercapture', release, { signal })
    return () => {
      stop()
      locate.current = null
      observer.disconnect()
      listeners.abort()
    }
  }, [items, locate])

  return (
    <div className="platform-management-content">
      <div className="platform-carousel" ref={rootRef} role="group" aria-roledescription="轮播" aria-label="平台图标预览" tabIndex={-1}>
        {items.map((item, index) => (
          <button type="button" key={item.value} data-cc-index={index} data-shortcut={item.value}
            data-lifted={lifted === item.value || undefined} aria-label={item.label}
            aria-keyshortcuts="Enter Space" onKeyDown={event => {
              if (event.key !== 'Enter' && event.key !== ' ') return
              event.preventDefault()
              add(item.value)
            }}
            aria-current={index === front ? 'true' : undefined} tabIndex={index === front ? 0 : -1}>
            <span className="carousel-tile">{item.icon}</span>
          </button>
        ))}
      </div>
    </div>
  )
}
