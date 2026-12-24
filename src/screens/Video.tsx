import { useEffect, useLayoutEffect, useRef, useState, type RefObject } from 'react'
import type Hls from 'hls.js'
import { Icon } from '../ui'

// Only the selected card mounts a decoder. Observe the nearby cards once,
// including the scrollable detail sheet, and leave the bottom tab bar clear.
const cards = new Map<HTMLElement, (active: boolean) => void>()
const nearby = new Set<HTMLElement>()
let selected: HTMLElement | undefined
let pinned: HTMLElement | undefined
let observer: IntersectionObserver | undefined
let frame = 0
let background = false

function select(next?: HTMLElement) {
  if (selected === next) return
  if (selected) {
    const old = selected.querySelector('video')
    if (old) {
      old.muted = true
      old.pause()
    }
    cards.get(selected)?.(false)
  }
  selected = next
  if (next) cards.get(next)?.(true)
}
function measure() {
  frame = 0
  if (document.hidden || background) return select()
  if (pinned && cards.has(pinned)) return select(pinned)
  const full = document.fullscreenElement || document.querySelector('.post-video.expanded')
  if (full instanceof HTMLElement && cards.has(full)) return select(full)
  const dialog = document.querySelector('dialog[open]')
  const header = dialog ? dialog.querySelector('header') : document.querySelector('.page-title')
  const top = header?.getBoundingClientRect().bottom ?? 0
  const bottom = dialog
    ? dialog.getBoundingClientRect().bottom
    : document.querySelector('.bottom-tabs')?.getBoundingClientRect().top ?? innerHeight
  let best: HTMLElement | undefined
  let distance = Infinity
  for (const node of nearby) {
    if (dialog && !dialog.contains(node)) continue
    const box = node.getBoundingClientRect()
    const visible = Math.min(bottom, box.bottom) - Math.max(top, box.top)
    if (!box.height || visible < Math.min(box.height, bottom - top) * 0.5) continue
    const score = Math.abs((box.top + box.bottom - top - bottom) / 2) - (node === selected ? 22 : 0)
    if (score < distance) {
      best = node
      distance = score
    }
  }
  select(best)
}
function schedule() {
  if (!frame) frame = requestAnimationFrame(measure)
}
function visibility() {
  if (document.hidden || background) select()
  else schedule()
}
function pause() {
  background = true
  visibility()
}
function resume() {
  background = false
  visibility()
}
function watch(node: HTMLElement, activate: (active: boolean) => void) {
  if (!observer) {
    observer = new IntersectionObserver((entries) => {
      for (const entry of entries) {
        const card = entry.target as HTMLElement
        if (entry.isIntersecting && cards.has(card)) nearby.add(card)
        else nearby.delete(card)
      }
      schedule()
    })
    document.addEventListener('scroll', schedule, { capture: true, passive: true })
    document.addEventListener('visibilitychange', visibility)
    document.addEventListener('fullscreenchange', schedule)
    window.addEventListener('resize', schedule)
    window.addEventListener('chuan-pause', pause)
    window.addEventListener('chuan-resume', resume)
  }
  cards.set(node, activate)
  observer.observe(node)
  return () => {
    if (pinned === node) pinned = undefined
    if (selected === node) select()
    cards.delete(node)
    nearby.delete(node)
    observer?.unobserve(node)
    if (cards.size) return schedule()
    observer?.disconnect()
    observer = undefined
    document.removeEventListener('scroll', schedule, true)
    document.removeEventListener('visibilitychange', visibility)
    document.removeEventListener('fullscreenchange', schedule)
    window.removeEventListener('resize', schedule)
    window.removeEventListener('chuan-pause', pause)
    window.removeEventListener('chuan-resume', resume)
    cancelAnimationFrame(frame)
    frame = 0
    background = false
  }
}

function elapsed(seconds: number) {
  const whole = Math.floor(seconds)
  return Math.floor(whole / 60) + ':' + String(whole % 60).padStart(2, '0')
}

function Player({ src, position, fullscreen, toggleFull }: {
  src: string
  position: RefObject<number>
  fullscreen: boolean
  toggleFull: () => void
}) {
  const ref = useRef<HTMLVideoElement>(null)
  const wantPlay = useRef(true)
  const [state, setState] = useState<'loading' | 'playing' | 'paused' | 'error'>('loading')
  const [muted, setMuted] = useState(true)
  const [time, setTime] = useState(0)
  const [duration, setDuration] = useState(0)
  const [retry, setRetry] = useState(0)
  useEffect(() => {
    const video = ref.current!
    let hls: Hls | undefined
    let disposed = false
    let retried = false
    function play() {
      if (!disposed && wantPlay.current) {
        void video.play().catch(() => {
          if (!disposed && wantPlay.current) setState(video.error ? 'error' : 'paused')
        })
      }
    }
    async function load() {
      if (disposed) return
      if (src.endsWith('.m3u8') && import.meta.env.MODE === 'android') {
        const { default: Hls } = await import('hls.js')
        if (disposed) return
        if (Hls.isSupported()) {
          hls = new Hls({
            enableWorker: false,
            capLevelToPlayerSize: true,
            maxBufferLength: 10,
            maxMaxBufferLength: 18,
            maxBufferSize: 4 * 1024 * 1024,
            backBufferLength: 4,
            startPosition: position.current,
          })
          hls.on(Hls.Events.ERROR, (_, data) => {
            if (!data.fatal || disposed) return
            // The timeline may finish rendering the thumbnail just before
            // the platform requests its master playlist.
            if (!retried && data.details === Hls.ErrorDetails.MANIFEST_LOAD_ERROR) {
              retried = true
              timer = window.setTimeout(() => hls?.loadSource(src), 1200)
            } else setState('error')
          })
          hls.on(Hls.Events.MANIFEST_PARSED, play)
          hls.attachMedia(video)
          hls.loadSource(src)
          return
        }
      }
      video.src = src
      if (position.current) video.currentTime = position.current
      play()
    }
    video.muted = true
    setMuted(true)
    wantPlay.current = true
    setState('loading')
    // Fast flings should not start a network request for every passing card.
    let timer = window.setTimeout(() => {
      void load().catch(() => { if (!disposed) setState('error') })
    }, 160)
    return () => {
      disposed = true
      window.clearTimeout(timer)
      if (video.currentTime > 0) position.current = video.currentTime
      video.muted = true
      video.pause()
      hls?.destroy()
      video.removeAttribute('src')
      video.load()
    }
  }, [src, position, retry])

  function toggle() {
    const video = ref.current!
    if (state === 'error') {
      setRetry((i) => i + 1)
    } else if (state === 'paused') {
      wantPlay.current = true
      setState('loading')
      if (video.src) void video.play().catch(() => setState('error'))
    } else {
      wantPlay.current = false
      video.pause()
      setState('paused')
    }
  }
  function sound() {
    const video = ref.current!
    video.muted = !video.muted
    setMuted(video.muted)
  }

  const paused = state === 'paused'
  const error = state === 'error'
  return (
    <>
      <video
        ref={ref}
        muted={muted}
        playsInline
        loop
        preload="none"
        className={time > 0 || state === 'playing' ? 'started' : ''}
        onPlaying={() => setState('playing')}
        onWaiting={() => { if (wantPlay.current) setState('loading') }}
        onPause={() => { if (ref.current?.src && !ref.current.error) setState('paused') }}
        onError={() => { if (ref.current?.error) setState('error') }}
        onTimeUpdate={(e) => setTime(e.currentTarget.currentTime)}
        onDurationChange={(e) => {
          const length = e.currentTarget.duration
          if (Number.isFinite(length)) setDuration(length)
        }}
      />
      <button className="video-toggle" type="button" onClick={toggle}
        aria-label={error ? '重试播放' : paused ? '播放视频' : '暂停视频'}>
        {state === 'loading' && <span className="video-spinner" aria-hidden />}
        {(paused || error) && <span className="video-play"><Icon name={error ? 'refresh' : 'play'} filled={!error} /></span>}
      </button>
      <div className="video-controls">
        <button type="button" aria-label={muted ? '开启声音' : '静音'} onClick={sound}>
          <Icon name={muted ? 'mute' : 'sound'} size={19} />
        </button>
        <span className="video-time">
          {error ? '暂无法播放' : duration > 0 ? elapsed(time) + ' / ' + elapsed(duration) : ''}
        </span>
        {fullscreen && duration > 0 && (
          <input aria-label="播放进度" type="range" min={0} max={duration} step={0.1} value={time}
            onChange={(e) => { ref.current!.currentTime = e.currentTarget.valueAsNumber }} />
        )}
        <button type="button" aria-label={fullscreen ? '退出全屏' : '全屏播放'} onClick={toggleFull}>
          <Icon name={fullscreen ? 'shrink' : 'expand'} size={19} />
        </button>
      </div>
      {!fullscreen && duration > 0 && <div className="video-track"><i style={{ width: time / duration * 100 + '%' }} /></div>}
    </>
  )
}

export default function Video({ src, poster, enabled }: { src: string; poster?: string; enabled: boolean }) {
  const root = useRef<HTMLDivElement>(null)
  const position = useRef(0)
  const restore = useRef<(() => void) | undefined>(undefined)
  const [active, setActive] = useState(false)
  const [full, setFull] = useState(false)
  const [expanded, setExpanded] = useState(false)
  useLayoutEffect(() => {
    if (enabled) return watch(root.current!, setActive)
  }, [enabled])
  useEffect(() => {
    if (!enabled || (!active && pinned !== root.current)) return
    const node = root.current!
    const close = () => {
      if (pinned !== node) return
      setExpanded(false)
      setFull(false)
      // Android may reset the shell to scrollY=0 when moving the custom
      // fullscreen view back into the activity. Restore after its resize.
      const reset = restore.current
      reset?.()
      requestAnimationFrame(() => {
        if (pinned !== node || reset !== restore.current) return
        reset?.()
        pinned = undefined
        restore.current = undefined
        nearby.add(node)
        schedule()
      })
    }
    const sync = () => {
      if (document.fullscreenElement === node) setFull(true)
      else if (!document.fullscreenElement) close()
    }
    document.addEventListener('fullscreenchange', sync)
    window.addEventListener('chuan-exit-player', close)
    return () => {
      document.removeEventListener('fullscreenchange', sync)
      window.removeEventListener('chuan-exit-player', close)
    }
  }, [enabled, active])
  function toggleFull() {
    if (expanded) return window.dispatchEvent(new Event('chuan-exit-player'))
    if (full) return void document.exitFullscreen()
    const node = root.current!
    const sheet = node.closest('dialog')
    const top = sheet?.scrollTop ?? 0
    const y = window.scrollY
    pinned = node
    restore.current = () => {
      window.scrollTo(0, y)
      if (sheet) sheet.scrollTop = top
    }
    if (document.fullscreenEnabled) void node.requestFullscreen().catch(() => setExpanded(true))
    else setExpanded(true)
  }
  return (
    <div className={'post-video' + (expanded ? ' expanded' : '')} ref={root}>
      {poster && <img src={poster} alt="" loading="lazy" onError={(e) => { e.currentTarget.hidden = true }} />}
      {enabled && active ? (
        <Player src={src} position={position} fullscreen={full || expanded} toggleFull={toggleFull} />
      ) : (
        <button type="button" className="video-toggle" aria-label="播放视频" disabled={!enabled}
          onClick={() => select(root.current!)}>
          <span className="video-play"><Icon name="play" filled /></span>
        </button>
      )}
    </div>
  )
}
