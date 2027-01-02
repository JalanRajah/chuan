// Chuan's square-icon layout for the orbit preset of React Bits Circular Carousel.
// Copyright (c) 2026 David Haz. See ../LICENSES.txt for the full license.
const toRad = Math.PI / 180
const clamp = (n: number, low: number, high: number) => Math.max(low, Math.min(n, high))

/** As in Android, small lists form a ring. Longer lists wrap through a fixed front arc. */
export function measureRing(count: number, width: number, height: number) {
  const windowed = count >= 8
  const step = 360 / Math.max(count, 1)
  const anglePerIcon = windowed ? 18 : step
  const tilt = (windowed ? 14 : 19.5) * toRad
  const perspective = windowed ? 16 : 1500 / 220
  const pitch = 1.45 * (244 / 220)
  const radius = windowed ? 4.32 : count <= 1 ? 0 : pitch / (2 * Math.sin(Math.PI / Math.max(3, count)))
  const lift = radius * Math.sin(tilt)
  const scaleAt = (depth: number) => perspective / (perspective + radius * (1 - depth * Math.cos(tilt)))
  const center = windowed ? -.79 * lift : -(lift + .5) * (scaleAt(1) - scaleAt(-1)) / 2
  const rise = windowed ? 1.75 : (lift + .5) * (scaleAt(1) + scaleAt(-1)) / .88
  const size = Math.min(.1363 * width, height / rise, 76)
  const stride = windowed ? 1.4 : clamp(step * toRad * radius, 1, 1.35)

  function project(degrees: number) {
    const offset = (degrees - 360 * Math.round(degrees / 360)) / step
    const phase = offset * anglePerIcon * toRad
    const depth = Math.cos(phase)
    const side = Math.sin(phase)
    const scale = scaleAt(depth)
    // Keep the front five legible, fade the neighbours and hide the rest.
    const t = windowed ? clamp((Math.abs(offset) - 2) / 1.5, 0, 1) : 0
    const visibility = 1 - t * t * (3 - 2 * t)
    return {
      x: size * side * radius * scale,
      y: size * (depth * lift * scale + center),
      scale, depth,
      camera: size * perspective / scale,
      yaw: windowed ? offset * anglePerIcon : side * 39,
      opacity: visibility * (1 - .20 * ((1 - depth) / 2) ** 1.25),
    }
  }
  return { size, step, perPixel: step / Math.max(1, size * stride), project }
}

/** Bring an icon to the front by the shortest path across the wrap point. */
export function focusAngle(angle: number, index: number, step: number) {
  const target = -index * step
  return target + 360 * Math.round((angle - target) / 360)
}

export function snapAngle(angle: number, velocity: number, step: number) {
  const glide = Math.max(-.42 * step, Math.min(.42 * step, velocity * .10))
  return -Math.round(-(angle + glide) / step) * step
}
