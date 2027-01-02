import assert from 'node:assert/strict'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { runnerImport } from 'vite'

test('the settings dock and search keep their clear face when results cover colourful icons', async () => {
  // Check the final glass layer. The WebGL engine can dim it even when the CSS is transparent.
  const entry = fileURLToPath(new URL('../src/PlatformGlass.tsx', import.meta.url))
  const { module: { PlatformGlass } } = await runnerImport(entry, { configFile: false })
  for (const geometry of [{}, { droplet: 'merged', restHeight: 48 }, { droplet: 'apart', restHeight: 48 }]) {
    const bar = PlatformGlass(geometry)
    const layer = bar.type(bar.props)
    assert.equal(layer.props.backdrop, '.settings-sheet')
    assert.equal(layer.props.surface, 'clear')
    assert.equal(layer.props.tint, 0)
    assert.equal(layer.props.look.adaptive, false)
    assert.equal(layer.props.live, false)
    assert.equal(layer.props.except, '.lifted-shortcut')
    assert.equal(layer.props.droplet, geometry.droplet)
  }
})

test('only a receiving dock refracts the drag image and its canvas is discarded on exit', async () => {
  const entry = fileURLToPath(new URL('../src/PlatformGlass.tsx', import.meta.url))
  const { module: { PlatformGlass } } = await runnerImport(entry, { configFile: false })
  const live = PlatformGlass({ live: true })
  const idle = PlatformGlass({ live: false })
  const lens = live.type(live.props)
  assert.equal(lens.props.live, true)
  assert.equal(lens.props.except, undefined)
  assert.equal(lens.props.backdrop, '.settings-sheet')
  assert.notEqual(live.key, idle.key)
  assert.equal(PlatformGlass({ live: true }).key, live.key)
})
