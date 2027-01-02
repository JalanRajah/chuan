import { useEffect, useLayoutEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { createRoot } from 'react-dom/client'
import { Settings } from 'lucide-react'
import { GlassTabBar, GlassTabBarPanel } from './lib/glass-tab-bar'
import { AppSettingsPane } from './AppSettingsPane'
import { sampleIds } from './PlatformManagementPage'
import { readDockOrder, SLOT } from './dockEditor'
import { readStartPage, saveStartPage } from './settings'
import { attachSettingsPull } from './settingsPull'
import { ActionContent } from './ActionContent'
import { usePlatformActions } from './PlatformActions'
import clip from './media/clip.mp4'
import avatar from './media/avatar.jpg'
import { XPreview, type XPage } from './XPreview'
import { SiteControls } from './SiteControls'
import { emptyAccounts, liveMode, useLive } from './live'
import instagramIcon from './media/instagram.svg'
import xIcon from './media/x.svg'
import './style.css'
import './live.css'

import { ig, x, xhs as red, dy, sectionFor, isXAction, type PlatformAction, type SectionAction } from './platform'
import { Search } from './Search'
import { activeProfile, manyAccounts, readAccounts, saveAccounts, selectAccount, type Platform } from './previewAccounts'
import { xhs, note, Glyph } from './visual'
import ocean from './media/ocean.png'
import sea from './media/sea.jpg'
import kyoto from './media/kyoto.webp'
import alps from './media/alps.webp'
import tokyo from './media/tokyo.webp'
import redIcon from './media/red.svg'
import dyIcon from './media/dy.svg'

// The bundled Android viewer has real system bars, including when used with live sessions.
const longAccountDemo = new URLSearchParams(location.search).get('accounts') === 'many'
const androidPreview = location.origin === 'https://appassets.androidplatform.net'
document.documentElement.toggleAttribute('data-android-preview', androidPreview)
document.documentElement.toggleAttribute('data-live', liveMode)
document.documentElement.toggleAttribute('data-css-glass', androidPreview && new URLSearchParams(location.search).get('glass') === 'css')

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
          <b>@慢慢开花</b>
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
            <small><img alt="" src={sea} />慢慢看海</small>
          </article>
          <article>
            <video src={clip} muted preload="auto" playsInline />
            <h3>把花开的几秒留下来</h3>
            <small><img alt="" src={avatar} />五月花园</small>
          </article>
          <article>
            <img src={tokyo} alt="" />
            <h3>夜晚十点的东京街头</h3>
            <small><img alt="" src={kyoto} />街角档案</small>
          </article>
        </div>
        <div>
          <article>
            <img alt="" className="forest" src={avatar} />
            <h3>在日落之前，去林间走一走</h3>
            <small><img alt="" src={alps} />山野来信</small>
          </article>
          <article>
            <img alt="" className="detail" src={kyoto} />
            <h3>傍晚的京都，沿着小路去看八坂塔</h3>
            <small><img alt="" src={tokyo} />行走日记</small>
          </article>
          <article>
            <img src={alps} alt="" />
            <h3>登山日记，云层之上</h3>
            <small><img alt="" src={ocean} />山海之间</small>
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
function useOverlayInk(tab: Platform, account: string | null, sheetOpen: boolean, page?: PlatformAction) {
  useLayoutEffect(() => {
    if (sheetOpen || tab === 'x') {
      // X has no Chuan header. Do not sample the website or a hidden timeline for ink.
      if (tab === 'x') document.querySelectorAll('.system > *').forEach(el => {
        el.toggleAttribute('data-dark', true)
        el.toggleAttribute('data-copy', true)
      })
      return
    }
    const host = document.getElementById('viewer')!
    const search = document.getElementById('topsearch')!
    const gear = host.querySelector<HTMLButtonElement>('.settings-open')!
    const shell = search.querySelector<HTMLElement>('.search-shell')!
    const labels = host.querySelectorAll<HTMLElement>('.system > *')
    function refresh() {
      const active = host.querySelector<HTMLElement>('[role=tabpanel]:not([hidden])')
      if (!active) return
      const paper = tab === 'xhs'
      const at = (x: number, y: number) => {
        const item = document.elementsFromPoint(x, y).find((node) => active.contains(node))
        return item?.closest('img,video,[data-photo],.post-media,.portrait') ?? null
      }
      const zone = shell.getBoundingClientRect()
      const cx = zone.x + zone.width / 2,
        cy = zone.y + zone.height / 2
      const left = gear.getBoundingClientRect()
      gear.toggleAttribute('data-paper', paper && !at(left.x + left.width / 2, left.y + left.height / 2))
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
  }, [tab, account, sheetOpen, page])
}

type SettingsPage = 'settings' | 'start' | 'platforms'

function Viewer() {
  const [dockOrder, setDockOrder] = useState(() => readDockOrder(platforms.map(p => p.value), sampleIds))
  // Keep every panel mounted, including an unpinned page currently being read.
  const pinned = useMemo(() => dockOrder.flatMap(id => platforms.filter(p => p.value === id)), [dockOrder])
  const [startPage, setStartPage] = useState(() => readStartPage(liveMode ? [x, ...platforms] : platforms))
  // An explicit preview link takes priority for this visit only.
  const [tab, setTab] = useState<Platform>(
    () => platforms.find((item) => item.value === location.hash.slice(1))?.value ?? startPage,
  )
  const current = platforms.find((p) => p.value === tab)!
  const [settingsPage, setSettingsPage] = useState<SettingsPage | null>(() => {
    if (location.hash === '#settings') return 'settings'
    if (location.hash === '#platforms') return 'platforms'
    return null
  })
  const platformsOpen = settingsPage === 'platforms'
  const pickingStart = settingsPage === 'start'
  const sheetOpen = settingsPage !== null
  const settingsLayer = useRef<HTMLDivElement>(null)
  const settingsButton = useRef<HTMLButtonElement>(null)
  const sheetNav = useRef<HTMLButtonElement>(null)
  const startLink = useRef<HTMLButtonElement>(null)
  const platformLink = useRef<HTMLButtonElement>(null)
  const returnFocus = useRef<typeof settingsButton | null>(null)
  const [book, setBook] = useState(liveMode ? emptyAccounts : longAccountDemo ? manyAccounts : readAccounts)
  function chooseAccount(platform: Platform, handle: string) {
    if (liveMode) {
      if (handle === '+add' || book[platform].active !== handle) {
        reader.send(handle === '+add' ? 'add' : 'account', { site: platform, key: handle })
        setTab(platform)
        setPages(previous => ({ ...previous, [platform]: undefined }))
        if (sheetOpen) dismissSettings()
      }
      return
    }
    const next = selectAccount(book, platform, handle)
    if (next === book) return
    if (platform === 'x') setXPage('for-you')
    setBook(next)
    if (!longAccountDemo) saveAccounts(next)
  }
  const selected = book[tab].active
  const [xPage, setXPage] = useState<XPage>('for-you')
  const [pages, setPages] = useState<Partial<Record<Platform, SectionAction>>>({})
  function changePage(next?: PlatformAction) {
    if (next?.id === 'settings') return openSettings()
    if (liveMode) {
      if (next) reader.send('action', { id: next.id })
      return
    }
    if (tab === 'x') {
      if (!next) return setXPage('for-you')
      if (isXAction(next)) setXPage(next.id === 'x-following' ? 'following' : next.id)
      return
    }
    const section = sectionFor(next)
    setPages(previous => previous[tab] === section ? previous : { ...previous, [tab]: section })
  }
  const actions = usePlatformActions(current, changePage, book[tab], chooseAccount)
  const reader = useLive(tab, actions.open || sheetOpen, setBook)
  const page = pages[tab]
  // An unpinned start page still needs a way back to platform management.
  const showSettings = tab !== 'x' || !pinned.some(p => p.value === 'x')
  const day = liveMode ? !reader.page?.video : tab === 'x' || tab === 'xhs'
  const visible = !sheetOpen
  const video = liveMode ? !!reader.page?.video : (tab === 'dy' && !page) || page?.id === 'reels'
  useKeyboard()
  useOverlayInk(tab, selected, sheetOpen, page)

  function showFeed() {
    changePage()
    document.querySelector<HTMLElement>('.dock [aria-selected=true]')?.focus({ preventScroll: true })
  }
  function content(platform: Platform, home: ReactNode) {
    const target = pages[platform]
    return (
      <GlassTabBarPanel value={platform}>
        <div className="home-content" hidden={!!target}>{home}</div>
        {target && (
          <ActionContent
            key={target.id}
            action={target}
            active={tab === platform && visible}
            back={showFeed}
          />
        )}
      </GlassTabBarPanel>
    )
  }

  function openSettings() {
    actions.clear()
    setSettingsPage('settings')
  }
  function dismissSettings() {
    returnFocus.current = settingsButton
    setSettingsPage(null)
  }
  function settingsBack() {
    if (!pickingStart && !platformsOpen) return dismissSettings()
    returnFocus.current = pickingStart ? startLink : platformLink
    setSettingsPage('settings')
  }
  function chooseStartPage(value: Platform) {
    if (!saveStartPage(value)) return false
    setStartPage(value)
    settingsBack()
    return true
  }
  useLayoutEffect(() => {
    if (sheetOpen && !pickingStart) return attachSettingsPull(settingsLayer.current!, dismissSettings)
  }, [settingsPage])
  useLayoutEffect(() => {
    if (pickingStart) return // The picker focuses the checked option.
    // Once the previous page is mounted again, restore focus before the next keypress.
    const target = returnFocus.current ?? (sheetOpen ? sheetNav : null)
    returnFocus.current = null
    if (target === settingsButton && !showSettings)
      document.querySelector<HTMLElement>('.dock [aria-selected=true]')?.focus({ preventScroll: true })
    else target?.current?.focus({ preventScroll: true })
  }, [settingsPage])
  useEffect(() => {
    function key(e: KeyboardEvent) {
      if (e.defaultPrevented || actions.open || document.querySelector('.x-topic-layer')) return
      if (tab === 'x' && !sheetOpen && !reader.recent && (e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault()
        if (liveMode) reader.send('action', { id: 'search' })
        else setXPage('search')
        return
      }
      if (e.key !== 'Escape') return
      if (platformsOpen) {
        if (settingsLayer.current?.querySelector('[data-lifting]') || e.isComposing) return
        const dismiss = settingsLayer.current?.querySelector<HTMLButtonElement>('.platform-search-outside, .platform-accounts-dismiss')
        if (dismiss) {
          e.preventDefault()
          dismiss.click()
          return
        }
      }
      if (sheetOpen) settingsBack()
      else if (reader.recent) reader.closeHistory()
      else if (tab === 'x' && xPage !== 'for-you' && !document.querySelector('.x-popup, .x-tab-popover')) showFeed()
      else if (page && !reader.header && document.getElementById('topsearch')?.dataset.phase === 'closed') showFeed()
      else return
      e.preventDefault()
    }
    window.addEventListener('keydown', key, true)
    return () => window.removeEventListener('keydown', key, true)
  }, [settingsPage, actions.open, page, xPage, tab, reader.header, reader.recent])
  useEffect(() => {
    document.documentElement.classList.toggle('daylight', day)
  }, [day])
  return (
    <>
      <div className="reader-page" data-site={tab} inert={sheetOpen}>
        {showSettings && <button
          ref={settingsButton}
          type="button"
          className="settings-open"
          aria-label="打开设置"
          aria-haspopup="dialog"
          aria-controls="settings-sheet"
          aria-expanded={sheetOpen}
          onClick={openSettings}
        >
          <Settings size={24} strokeWidth={1.85} aria-hidden="true" />
        </button>}
        <GlassTabBar
          items={pinned}
          aria-label="切换平台"
          value={tab}
          onReselect={sheetOpen ? undefined : actions.toggle}
          actionsExpanded={actions.open}
          onDismissActions={actions.clear}
          onValueChange={(v) => {
            actions.clear()
            setTab(v)
          }}
          surface="clear"
          lens="liquid"
          live={video && visible}
          className={day ? 'dock day' : 'dock'}
          style={{ width: pinned.length * SLOT + 6 }}
        >
          {liveMode ? platforms.map(platform => (
            <GlassTabBarPanel key={platform.value} value={platform.value}>{null}</GlassTabBarPanel>
          )) : <>
            {content('ig', <Ocean />)}
            <GlassTabBarPanel value="x">
              <XPreview key={book.x.active} page={xPage} onPage={setXPage} profile={activeProfile(book.x)}
                active={tab === 'x' && visible && !actions.open} />
            </GlassTabBarPanel>
            {content('xhs', <Notes />)}
            {content('dy', <Reels visible={tab === 'dy' && !page && visible} />)}
          </>}
        </GlassTabBar>
        {liveMode && <SiteControls reader={reader} />}
        {actions.layer}
        {tab !== 'x' && <Search
          key={tab + '-' + selected}
          site={current}
          offline={androidPreview}
          webVideo={video && visible}
        />}
      </div>
      <AppSettingsPane
        layerRef={settingsLayer}
        open={sheetOpen}
        platformsOpen={platformsOpen}
        accounts={book}
        onAccount={chooseAccount}
        startLink={startLink}
        pickingStart={pickingStart}
        startPage={startPage}
        current={current}
        platforms={platforms}
        dockOrder={dockOrder}
        onDockChange={setDockOrder}
        onStart={() => setSettingsPage('start')}
        onChoose={chooseStartPage}
        onBack={settingsBack}
        onDismiss={dismissSettings}
        navRef={sheetNav}
        platformsRef={platformLink}
        onPlatforms={() => setSettingsPage('platforms')}
      />
      {!androidPreview && <Bars />}
    </>
  )
}
createRoot(document.getElementById('viewer')!).render(
  liveMode && !window.chuanLive ? <p role="alert">请更新 Android System WebView 后重试</p> : <Viewer />
)
