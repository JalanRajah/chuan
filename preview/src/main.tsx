import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { GlassTabBar, GlassTabBarPanel } from './lib/glass-tab-bar'
import { allowReposition } from './dock'
import clip from './media/clip.mp4'
import avatar from './media/avatar.jpg'
import { XFeed } from './XFeed'
import instagramIcon from './media/instagram.svg'
import xIcon from './media/x.svg'
import './style.css'

import { ig, x, xhs as red, dy } from './platform'
import { Search } from './Search'
import { useAccountWave } from './account-wave'
import { GlassCard } from './lib/glass-card'
import { xhs, note, Glyph } from './visual'
import ocean from './media/ocean.png'
import sea from './media/sea.jpg'
import kyoto from './media/kyoto.webp'
import alps from './media/alps.webp'
import tokyo from './media/tokyo.webp'
import redIcon from './media/red.svg'
import dyIcon from './media/dy.svg'

// The Android preview is an isolated asset, with system bars supplied by the OS.
const androidPreview = location.origin === 'https://appassets.androidplatform.net'
document.documentElement.toggleAttribute('data-android-preview', androidPreview)

const platforms = [
  {
    ...ig,
    icon: (
      <span className="platform-icon">
        <img alt="" draggable={false} src={instagramIcon} />
        <svg viewBox="0 0 24 24" fill="none">
          <g stroke="currentColor" strokeWidth="2.15">
            <rect x="2" y="2" width="20" height="20" rx="5.9" />
            <circle cx="12" cy="12" r="4.86" />
          </g>
          <circle cx="17.9" cy="6.1" r="1.34" fill="currentColor" />
        </svg>
      </span>
    ),
  },
  {
    ...x,
    icon: (
      <span className="platform-icon">
        <img alt="" draggable={false} src={xIcon} />
        <svg viewBox="0 0 24 24">
          <path
            fill="currentColor"
            fillRule="evenodd"
            d="M18.9 2H22l-7.8 8.9L23 22h-6.9l-5.4-7.1L4.5 22H1.3l8-9.2L1 2h7.1l5 6.5ZM17.1 20.3h2L7 3.9H5.4Z"
          />
        </svg>
      </span>
    ),
  },
  {
    ...red,
    icon: (
      <span className="platform-icon">
        <img src={redIcon} draggable="false" alt="" />
        <svg viewBox="0 0 24 24" fill="currentColor">
          <path
            d={xhs}
            fill="none"
            stroke="currentColor"
            strokeWidth="1.28"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
          <circle cx="22.2" cy="9.35" r=".72" />
        </svg>
      </span>
    ),
  },
  {
    ...dy,
    icon: (
      <span className="platform-icon">
        <img src={dyIcon} draggable="false" alt="" />
        <svg viewBox="0 0 24 24" fill="currentColor">
          <path d={note} />
        </svg>
      </span>
    ),
  },
] as const

type Platform = (typeof platforms)[number]['value']
const accounts = [
  { name: 'Adam Marsh', handle: '@adam.marsh', photo: avatar, following: '128', followers: '2,416' },
  { name: 'Priya Raman', handle: '@priya', photo: alps, following: '0', followers: '1.2万' },
  { name: 'Nora Wilder', handle: '@nora.wilder', photo: sea, following: '20', followers: '737' },
]
const clock = (t: number) => '0:' + Math.floor(t).toString().padStart(2, '0')

function Reels({ visible }: { visible: boolean }) {
  const player = useRef<HTMLVideoElement>(null)
  const rail = useRef<HTMLDivElement>(null)
  const slider = useRef<HTMLDivElement>(null)
  const progress = useRef<HTMLDivElement>(null)
  const elapsed = useRef<HTMLTimeElement>(null)
  const seeking = useRef(false)
  const [playing, setPlaying] = useState(true)

  function sync() {
    const v = player.current!
    if (!visible || !playing || document.hidden || seeking.current) v.pause()
    else
      v.play().catch((e) => {
        if (e.name === 'NotAllowedError') setPlaying(false)
      })
  }
  useEffect(() => {
    sync()
    document.addEventListener('visibilitychange', sync)
    const key = (e: KeyboardEvent) => {
      if (visible && e.code === 'Space' && e.target === document.body) {
        e.preventDefault()
        setPlaying((p) => !p)
      }
    }
    document.addEventListener('keydown', key)
    return () => {
      document.removeEventListener('visibilitychange', sync)
      document.removeEventListener('keydown', key)
    }
  }, [playing, visible])

  useEffect(() => {
    const v = player.current!
    let frame = 0
    function update() {
      const t = v.currentTime
      progress.current!.style.width = Math.min(100, (100 * t) / (v.duration || 5)) + '%'
      const value = clock(t)
      if (elapsed.current!.textContent !== value) elapsed.current!.textContent = value
      slider.current!.setAttribute('aria-valuenow', t.toFixed(1))
    }
    function loop() {
      update()
      if (!v.paused) frame = requestAnimationFrame(loop)
    }
    function resume() {
      cancelAnimationFrame(frame)
      loop()
    }
    v.addEventListener('play', resume)
    v.addEventListener('timeupdate', update)
    update()
    if (!v.paused) resume()
    return () => {
      cancelAnimationFrame(frame)
      v.removeEventListener('play', resume)
      v.removeEventListener('timeupdate', update)
    }
  }, [])

  function seek(e: React.PointerEvent<HTMLDivElement>) {
    const v = player.current!
    const r = rail.current!.getBoundingClientRect()
    if (v.duration && seeking.current)
      v.currentTime = Math.max(0, Math.min(v.duration - 0.02, (v.duration * (e.clientX - r.left)) / r.width))
  }

  return (
    <section id="reel" aria-label="抖音视频示例">
      <video
        id="clip"
        ref={player}
        muted
        loop
        playsInline
        preload="auto"
        disablePictureInPicture
        disableRemotePlayback
        src={clip}
      />
      <div id="shade" />

      <button id="playArea" aria-label={playing ? '暂停' : '播放'} onClick={() => setPlaying((p) => !p)}>
        <span id="playMark" hidden={playing}>
          <svg viewBox="0 0 32 32">
            <path d="M5.8 4.8Q5.8 1.7 8.8 3.3L28 14.3Q31 16 28 17.7L8.8 28.7Q5.8 30.3 5.8 27.2Z" />
          </svg>
        </span>
      </button>
      <aside id="meta">
        <div id="author">
          <img alt="" src={avatar} draggable={false} />
          <b>慢慢开花</b>
        </div>
        <p>花开只用五秒。</p>
      </aside>
      <div
        id="scrub"
        ref={slider}
        role="slider"
        aria-label="播放进度"
        tabIndex={0}
        aria-valuemin={0}
        aria-valuemax={5}
        onPointerDown={(e) => {
          seeking.current = true
          e.currentTarget.setPointerCapture(e.pointerId)
          player.current!.pause()
          seek(e)
        }}
        onPointerMove={seek}
        onLostPointerCapture={() => {
          seeking.current = false
          sync()
        }}
        onKeyDown={(e) => {
          if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return
          e.preventDefault()
          const v = player.current!
          v.currentTime = Math.max(
            0,
            Math.min((v.duration || 5) - 0.02, v.currentTime + (e.key === 'ArrowRight' ? 0.5 : -0.5)),
          )
        }}
      >
        <time id="elapsed" ref={elapsed}>
          0:00
        </time>
        <div id="rail" ref={rail}>
          <div ref={progress} id="progress" />
        </div>
        <time id="duration">0:05</time>
      </div>
    </section>
  )
}

function Ocean() {
  return (
    <section className="tide" aria-label="Instagram Reels 画面示例">
      <img className="cover" draggable="false" src={ocean} alt="一位冲浪者沿着翻涌的碧色海浪滑行" />
      <aside className="ocean-meta">
        <div>
          <img alt="" src={sea} draggable="false" />
          <b>slow.tide</b>
        </div>
        <p>等一阵离岸风。</p>
      </aside>
    </section>
  )
}
function Notes() {
  return (
    <section className="notes scroller" aria-label="小红书图文示例">
      <div className="columns">
        <div>
          <article>
            <img alt="" src={ocean} />
            <h3>海浪的纹路，是清晨留给海岸的信</h3>
            <small>慢慢看海</small>
          </article>
          <article>
            <video src={clip} muted preload="auto" playsInline />
            <h3>把花开的几秒留下来</h3>
            <small>五月花园</small>
          </article>
          <article>
            <img src={tokyo} alt="" />
            <h3>夜晚十点的东京街头</h3>
            <small>街角档案</small>
          </article>
        </div>
        <div>
          <article>
            <img alt="" className="forest" src={avatar} />
            <h3>在日落之前，去林间走一走</h3>
            <small>山野来信</small>
          </article>
          <article>
            <img alt="" className="detail" src={kyoto} />
            <h3>傍晚的京都，沿着小路去看八坂塔</h3>
            <small>行走日记</small>
          </article>
          <article>
            <img src={alps} alt="" />
            <h3>登山日记，云层之上</h3>
            <small>山海之间</small>
          </article>
        </div>
      </div>
    </section>
  )
}
function Bars() {
  return (
    <div className="system" aria-hidden="true">
      <time>09:41</time>
      <div>
        <Glyph name="wifi" size={15} />
        <Glyph name="signal" size={14} />
        <Glyph name="battery" size={16} />
      </div>
    </div>
  )
}
function useKeyboard() {
  useEffect(() => {
    const v = window.visualViewport
    let refHeight = innerHeight
    function detect() {
      if (document.activeElement !== document.getElementById('keyword') && innerHeight > refHeight - 100)
        refHeight = innerHeight
      const present =
        refHeight - (v?.height ?? innerHeight) > 105 &&
        (v?.scale ?? 1) < 1.1 &&
        matchMedia('(pointer: coarse)').matches
      document.body.toggleAttribute('data-ime', present)
    }
    function rotate() {
      refHeight = innerHeight
      detect()
    }
    detect()
    v?.addEventListener('resize', detect)
    window.addEventListener('resize', detect)
    window.addEventListener('orientationchange', rotate)
    return () => {
      v?.removeEventListener('resize', detect)
      window.removeEventListener('resize', detect)
      window.removeEventListener('orientationchange', rotate)
    }
  }, [])
}

// This logic changes only foreground contrast. It cannot change feed geometry.
// No pixels are read back from another site. These are the preview's local elements.
function useOverlayInk(tab: Platform, home: number, sidebar: boolean) {
  useLayoutEffect(() => {
    if (sidebar) return
    const host = document.getElementById('viewer')!
    const search = document.getElementById('topsearch')!
    const menu = host.querySelector<HTMLButtonElement>('.sidebar-open')!
    const shell = search.querySelector<HTMLElement>('.search-shell')!
    const labels = host.querySelectorAll<HTMLElement>('.system > *')
    function refresh() {
      const active = host.querySelector<HTMLElement>('[role=tabpanel]:not([hidden])')
      if (!active) return
      const paper = !!active.querySelector('.scroller')
      const at = (x: number, y: number) => {
        const item = document.elementsFromPoint(x, y).find((node) => active.contains(node))
        return item?.closest('img,video,[data-photo],.portrait') ?? null
      }
      const zone = shell.getBoundingClientRect()
      const cx = zone.x + zone.width / 2,
        cy = zone.y + zone.height / 2
      const left = menu.getBoundingClientRect()
      menu.toggleAttribute('data-paper', paper && !at(left.x + left.width / 2, cy))
      // The curved rim refracts a narrow area outside the visible lens.
      // Keep dark lettering until the last strip of pale paper has cleared that rim.
      const reach = zone.height / 2 + 6
      const tiles = !paper
        ? []
        : zone.width <= 48
          ? [at(cx, cy)]
          : [cy - reach, cy, cy + reach].flatMap((y) => [
              at(zone.left + 12, y),
              at(cx, y),
              at(zone.right - 12, y),
            ])
      const tone = tiles.includes(null) ? 'paper' : new Set(tiles).size > 1 ? 'mixed' : 'photo'
      if (host.dataset.overlay !== tone) {
        host.dataset.overlay = tone
        search.querySelector('.search-glass')?.dispatchEvent(new Event('glass-measure'))
      }
      const box = host.getBoundingClientRect()
      const mid = box.left + box.width / 2
      const photoAtBottom = !paper || !!(at(mid - 18, box.bottom - 9) || at(mid + 18, box.bottom - 9))
      if (host.hasAttribute('data-handle-light') !== photoAtBottom)
        host.toggleAttribute('data-handle-light', photoAtBottom)
      for (const el of labels) {
        const p = el.getBoundingClientRect()
        const under = paper ? at(p.x + p.width / 2, p.y + p.height / 2) : null
        const onCopy = paper && !under
        if (el.hasAttribute('data-copy') !== onCopy) el.toggleAttribute('data-copy', onCopy)
        const dark = paper && (!under || under.classList.contains('forest'))
        if (el.hasAttribute('data-dark') !== dark) el.toggleAttribute('data-dark', dark)
      }
    }
    let frame = 0
    const queue = () => {
      if (!frame)
        frame = requestAnimationFrame(() => {
          frame = 0
          refresh()
        })
    }
    const fit = new ResizeObserver(queue)
    fit.observe(host)
    fit.observe(shell)
    host.addEventListener('scroll', queue, { passive: true, capture: true })
    host.addEventListener('load', queue, true)
    refresh()
    queue()
    return () => {
      fit.disconnect()
      cancelAnimationFrame(frame)
      host.removeEventListener('scroll', queue, true)
      host.removeEventListener('load', queue, true)
    }
  }, [tab, home, sidebar])
}

function Viewer() {
  const [tab, setTab] = useState<Platform>(
    () => platforms.find((item) => item.value === location.hash.slice(1))?.value ?? platforms[0].value,
  )
  const current = platforms.find((p) => p.value === tab)!
  const [panel, showPanel] = useState<number | null>(null)
  const [sidebar, setSidebar] = useState(false)
  const menu = useRef<HTMLButtonElement>(null)
  const close = useRef<HTMLButtonElement>(null)
  const manage = useRef<HTMLButtonElement>(null)
  const activeAccount = useRef<HTMLButtonElement>(null)
  const [choice, choose] = useState<Record<string, number>>({})
  const selected = choice[tab] ?? 2
  const wave = useAccountWave(panel !== null)
  const [home, reset] = useState(0)
  const day = tab === 'x' || tab === 'xhs'
  useKeyboard()
  useOverlayInk(tab, home, sidebar)
  function openSidebar() {
    // The closed pane is translated left. Check where each item will land on the local post.
    const pane = document.getElementById('sidebar')!
    const shift = document.getElementById('viewer')!.getBoundingClientRect().left - pane.getBoundingClientRect().left
    for (const row of pane.querySelectorAll<HTMLElement>('.sidebar-stat, .sidebar-manage')) {
      const rect = row.getBoundingClientRect()
      const x = rect.left + shift + rect.width / 2
      const behind = document.elementsFromPoint(x, rect.top + rect.height / 2)
      row.toggleAttribute('data-paper', !behind.some((el) => el.matches('.x-reading img, .x-reading video')))
    }
    setSidebar(true)
  }
  function dismissSidebar() {
    setSidebar(false)
    requestAnimationFrame(() => menu.current?.focus({ preventScroll: true }))
  }
  useLayoutEffect(() => {
    if (sidebar) (manage.current ?? close.current)?.focus({ preventScroll: true })
    if (panel !== null) activeAccount.current?.focus({ preventScroll: true })
  }, [sidebar, panel])
  useEffect(() => allowReposition(document.querySelector<HTMLElement>('.dock')!), [])
  useEffect(() => {
    const dock = document.querySelector<HTMLElement>('.dock')!
    let timer = 0,
      sx = 0,
      sy = 0
    function cancel() {
      clearTimeout(timer)
    }
    function down(e: PointerEvent) {
      cancel()
      const item = (e.target as Element).closest('[role=tab]')
      if (item?.getAttribute('aria-selected') !== 'true' || e.button !== 0 || !e.isPrimary) return
      sx = e.clientX
      sy = e.clientY
      timer = window.setTimeout(() => {
        showPanel(dock.offsetTop)
      }, 535)
    }
    function move(e: PointerEvent) {
      if (Math.hypot(sx - e.clientX, sy - e.clientY) > 6) cancel()
    }
    function key(e: KeyboardEvent) {
      if (e.key !== 'Escape' || (!sidebar && panel === null)) return
      e.preventDefault()
      if (sidebar) dismissSidebar()
      else showPanel(null)
    }
    function menu(e: Event) {
      e.preventDefault()
    }
    dock.addEventListener('pointerdown', down, true)
    window.addEventListener('pointermove', move, true)
    window.addEventListener('pointerup', cancel, true)
    window.addEventListener('pointercancel', cancel, true)
    dock.addEventListener('contextmenu', menu)
    window.addEventListener('keydown', key, true)
    return () => {
      cancel()
      dock.removeEventListener('pointerdown', down, true)
      window.removeEventListener('pointermove', move, true)
      window.removeEventListener('pointerup', cancel, true)
      window.removeEventListener('pointercancel', cancel, true)
      window.removeEventListener('keydown', key, true)
      dock.removeEventListener('contextmenu', menu)
    }
  }, [sidebar, panel])
  useEffect(() => {
    document.documentElement.classList.toggle('daylight', day)
    const dock = document.querySelector<HTMLElement>('.dock')!
    const active = dock.querySelector<HTMLElement>('[aria-selected=true]')
    function takeHome() {
      if (panel !== null) return
      const field = document.getElementById('keyword') as HTMLInputElement | null
      field?.blur()
      document
        .querySelectorAll<HTMLElement>('[role=tabpanel]:not([hidden]) .scroller')
        .forEach((e) => e.scrollTo({ top: 0, behavior: 'instant' }))
      reset((n) => n + 1)
    }
    active?.addEventListener('click', takeHome)
    return () => active?.removeEventListener('click', takeHome)
  }, [tab, day, panel])
  return (
    <>
      <div className="reader-page" inert={sidebar}>
        <button
          ref={menu}
          type="button"
          className="sidebar-open"
          aria-label="打开侧边栏"
          aria-controls="sidebar"
          aria-expanded={sidebar}
          disabled={panel !== null}
          onClick={openSidebar}
        >
          <Glyph name="menu" size={26} />
        </button>
        <GlassTabBar
          items={platforms}
          aria-label="切换平台"
          value={tab}
          onValueChange={(v) => {
            showPanel(null)
            setTab(v)
          }}
          surface="clear"
          lens="liquid"
          live={tab === 'dy' && !sidebar}
          className={day ? 'dock day' : 'dock'}
          style={{ width: '214px' }}
        >
          <GlassTabBarPanel value="ig">
            <Ocean />
          </GlassTabBarPanel>
          <GlassTabBarPanel value="x">
            <XFeed />
          </GlassTabBarPanel>
          <GlassTabBarPanel value="xhs">
            <Notes />
          </GlassTabBarPanel>
          <GlassTabBarPanel value="dy">
            <Reels visible={tab === 'dy' && panel === null && !sidebar} />
          </GlassTabBarPanel>
        </GlassTabBar>
        <Search
          key={tab + '-' + home}
          site={current}
          offline={androidPreview}
          webVideo={tab === 'dy' && !sidebar}
        />
        <canvas ref={wave.canvas} className="account-wave" aria-hidden="true" data-glass-skip="" hidden />
        {panel !== null && (
          <aside
            className="sheet-pad"
            onPointerDown={(e) => {
              if (e.target === e.currentTarget) {
                e.preventDefault()
                showPanel(null)
              }
            }}
          >
            <GlassCard
              surface="liquid"
              role="dialog"
              aria-label={current.label + ' 账号示例'}
              aria-modal="true"
              blur={18}
              tint={0.76}
              className="account-sheet rounded-[20px]"
              style={{ top: panel >= 228 ? panel - 182 : panel + 55 }}
            >
              {accounts.map(({ name, photo, handle }, i) => (
                <button
                  key={i}
                  type="button"
                  ref={i === selected ? activeAccount : undefined}
                  data-selected={i === selected}
                  aria-pressed={i === selected}
                  onClick={(event) => {
                    showPanel(null)
                    if (i === selected) return
                    choose({ ...choice, [tab]: i })
                    reset((n) => n + 1)
                    wave.play(event.currentTarget, day)
                  }}
                >
                  <img src={photo} aria-hidden="true" alt="" />
                  <span>
                    {name}
                    <small>{handle}</small>
                  </span>
                  {i === selected && <Glyph name="done" size={18} />}
                </button>
              ))}
            </GlassCard>
          </aside>
        )}
      </div>
      <div
        className="sidebar-layer"
        role={sidebar ? 'dialog' : undefined}
        aria-modal={sidebar || undefined}
        aria-label={sidebar ? '侧边栏' : undefined}
        inert={!sidebar}
        data-glass-skip=""
      >
        {sidebar && (
          <button
            ref={close}
            type="button"
            className="sidebar-dismiss"
            aria-label="关闭侧边栏"
            onClick={dismissSidebar}
          />
        )}
        <aside id="sidebar">
          {tab === 'x' && (
            <div className="sidebar-accounts">
              <img
                className="sidebar-avatar"
                src={accounts[selected].photo}
                alt="当前 X 账号头像"
                draggable="false"
              />
              <div className="sidebar-stats">
                <span className="sidebar-stat"><strong>{accounts[selected].following}</strong> 正在关注</span>
                <span className="sidebar-stat"><strong>{accounts[selected].followers}</strong> 关注者</span>
              </div>
              <button
                ref={manage}
                type="button"
                className="sidebar-manage"
                aria-haspopup="dialog"
                onClick={() => {
                  setSidebar(false)
                  showPanel(document.querySelector<HTMLElement>('.dock')!.offsetTop)
                }}
              >
                <svg aria-hidden="true" viewBox="0 0 24 24" width="22" height="22" fill="none"
                  stroke="currentColor" strokeWidth="1.85" strokeLinecap="round">
                  <circle cx="9" cy="7" r="4" />
                  <path d="M2 21C2 13 16 13 16 21M16 3.5C20 4.5 20 9.5 16 10.5M18 15.5Q22 16.5 22 21" />
                </svg>
                账号管理
              </button>
            </div>
          )}
        </aside>
      </div>
      {!androidPreview && <Bars />}
    </>
  )
}
createRoot(document.getElementById('viewer')!).render(<Viewer />)
