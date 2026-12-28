import { useEffect, useRef, useState } from 'react'
import { drawDom } from './lib/dom-snapshot'
import {
  defaultStyle, duration, hexToRgb, lightStyle, makeParticles, newFront, particleAt, rimLumps, waveFront,
} from './lib/glass-wave-model'
import { WaveRenderer } from './lib/glass-wave-renderer'

// Only the blue center sweep from Liquid Glass Action Button. No pending state or page transition.
const [deep, vivid, sky, pale] = ['#0b3fb8', '#0a6cff', '#5aa9ff', '#d6e9ff'].map(hexToRgb)
const palette = {
  colors: [vivid, sky, deep, pale, vivid, hexToRgb('#98c9ff'), hexToRgb('#0b56dc')],
  ahead: pale,
  behind: deep,
}
const reduce = matchMedia('(prefers-reduced-motion: reduce)')

export function useAccountWave(open: boolean) {
  const canvas = useRef<HTMLCanvasElement>(null)
  const renderer = useRef<WaveRenderer | null>(null)
  const [switchTo, setSwitchTo] = useState<{ row: DOMRect; light: boolean } | null>(null)

  // Start shader compilation while the picker is visible. Reuse one context across switches.
  useEffect(() => {
    if (!open || reduce.matches || renderer.current) return
    try {
      const gl = new WaveRenderer(canvas.current!, { alpha: true })
      if (gl.ok) renderer.current = gl
    } catch {
      // WebViews without working WebGL use the same front with a CSS gradient.
    }
  }, [open])
  useEffect(() => () => renderer.current?.dispose(), [])

  useEffect(() => {
    if (!switchTo || reduce.matches) return
    const { row, light } = switchTo
    const layer = canvas.current!
    const host = layer.parentElement!
    const box = host.getBoundingClientRect()
    const k = Math.max(0.6, Math.min(2.2, Math.sqrt((box.width * box.height) / (393 * 852))))
    const w = box.width / k
    const h = box.height / k
    const source = { x: (row.left - box.left) / k, y: (row.top - box.top) / k, w: row.width / k, h: row.height / k }
    const base = defaultStyle('center')
    base.palette = palette
    base.cornerRadius = parseFloat(getComputedStyle(host.parentElement!).borderRadius) / k || 0
    // Keep the original front speed and shorten just the afterglow for repeated switches.
    base.rimFade = 1.85
    base.hairlineLinger = 0.25
    base.hairlineFade = 2
    base.particleLife = 1.75
    const style = light ? lightStyle(base) : base
    const seconds = duration(style)
    const front = newFront()
    const particles = makeParticles(style)
    const dots = { data: new Float32Array(particles.length * 3), count: 0 }
    const spot = { x: 0, y: 0, a: 0 }
    const scale = Math.min(devicePixelRatio, 1.5, Math.sqrt(850000 / (box.width * box.height)))
    layer.width = Math.round(box.width * scale)
    layer.height = Math.round(box.height * scale)

    let gl = renderer.current
    try {
      gl?.check()
      gl?.setSize(w, h)
      // The preview's own feed is the lens source. Leave a playing video live under the colour.
      const feed = host.querySelector<HTMLElement>('[role=tabpanel]:not([hidden])')
      if (gl && feed && !feed.querySelector('#reel')) {
        const picture = document.createElement('canvas')
        picture.width = layer.width
        picture.height = layer.height
        const ctx = picture.getContext('2d')
        if (ctx) {
          ctx.scale(scale, scale)
          ctx.fillStyle = light ? '#fff' : '#101216'
          ctx.fillRect(0, 0, box.width, box.height)
          drawDom(ctx, feed, { origin: box, region: box })
          gl.setScreen(picture, w, h, style.blur)
        }
      }
    } catch {
      gl?.clearScreen('content')
      gl = null
    }

    const stop = () => setSwitchTo(null)
    const events = new AbortController()
    for (const name of ['pointerdown', 'keydown', 'wheel', 'resize', 'pagehide'])
      window.addEventListener(name, stop, { capture: true, passive: true, signal: events.signal })
    document.addEventListener('visibilitychange', stop, { signal: events.signal })
    reduce.addEventListener('change', stop, { signal: events.signal })

    let frame = 0
    const start = performance.now()
    function draw(now: number) {
      const progress = (now - start) / (seconds * 1000)
      if (progress >= 1) return stop()
      waveFront(progress, source, w, h, style, null, front)
      if (gl && !gl.lost) {
        dots.count = 0
        for (const p of particles) {
          particleAt(p, front, source, style, spot)
          if (spot.a < 0.002) continue
          const i = dots.count++ * 3
          dots.data[i] = spot.x
          dots.data[i + 1] = spot.y
          dots.data[i + 2] = Math.floor(p.size * 10) + Math.min(spot.a, 0.999)
        }
        gl.render(front, style, rimLumps(front.time, w, h, style.cornerRadius, style.rimPulse), dots, {
          same: true, round: true, light,
        })
      } else {
        if (front.hasCleared) return stop()
        const r = front.radius * k
        layer.style.background = `radial-gradient(circle at ${front.ox * k}px ${front.oy * k}px,
          transparent ${r - 138 * k}px, #0b3fb844 ${r - 72 * k}px, #0a6cffbb ${r - 26 * k}px,
          #d6e9ff ${r}px, #5aa9ff99 ${r + 28 * k}px, transparent ${r + 78 * k}px)`
        layer.style.opacity = String(front.glow * style.strength)
      }
      frame = requestAnimationFrame(draw)
    }
    layer.hidden = false
    frame = requestAnimationFrame(draw)
    return () => {
      cancelAnimationFrame(frame)
      events.abort()
      layer.hidden = true
      layer.style.background = layer.style.opacity = ''
      gl?.clearScreen('content')
      gl?.clear()
    }
  }, [switchTo])

  return {
    canvas,
    play(row: HTMLElement, light: boolean) {
      if (!reduce.matches) setSwitchTo({ row: row.getBoundingClientRect(), light })
    },
  }
}
