import { useEffect, useRef, useState, type PointerEvent } from 'react'
import { createRoot } from 'react-dom/client'
import { GlassTabBar, GlassTabBarPanel } from './lib/glass-tab-bar'
import { allowReposition } from './dock'
import clip from './media/clip.mp4'
import avatar from './media/avatar.jpg'
import feed from './media/x.png'
import instagramIcon from './media/instagram.svg'
import xIcon from './media/x.svg'
import './style.css'

const platforms = [
  { value: 'ig', label: 'Instagram', icon:
    <span className="platform-icon">
      <img alt="" draggable={false} src={instagramIcon}/>
    <svg viewBox="0 0 24 24" fill="none">
      <g stroke="currentColor" strokeWidth="2.15">
        <rect x="2" y="2" width="20" height="20" rx="5.9"/>
        <circle cx="12" cy="12" r="4.86"/>
      </g>
      <circle cx="17.9" cy="6.1" r="1.34" fill="currentColor"/>
    </svg></span> },
  { value: 'x', label: 'X', icon:
    <span className="platform-icon">
      <img alt="" draggable={false} src={xIcon}/>
    <svg viewBox="0 0 24 24">
      <path fill="currentColor" fillRule="evenodd" d="M18.9 2H22l-7.8 8.9L23 22h-6.9l-5.4-7.1L4.5 22H1.3l8-9.2L1 2h7.1l5 6.5ZM17.1 20.3h2L7 3.9H5.4Z"/>
    </svg></span> }
] as const

type Platform = typeof platforms[number]['value']
const clock = (t: number) => '0:' + Math.floor(t).toString().padStart(2, '0')

function Reels({visible}: {visible: boolean}) {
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
    else v.play().catch(e => { if (e.name === 'NotAllowedError') setPlaying(false) })
  }
  useEffect(() => {
    sync()
    document.addEventListener('visibilitychange', sync)
    const key = (e: KeyboardEvent) => {
      if (visible && e.code === 'Space' && e.target === document.body) {
        e.preventDefault()
        setPlaying(p => !p)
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
      progress.current!.style.width = Math.min(100,100 * t / (v.duration || 5)) + '%'
      const value = clock(t)
      if (elapsed.current!.textContent !== value) elapsed.current!.textContent = value
      slider.current!.setAttribute('aria-valuenow',t.toFixed(1))
    }
    function loop() {
      update()
      if (!v.paused) frame = requestAnimationFrame(loop)
    }
    function resume() { cancelAnimationFrame(frame); loop() }
    v.addEventListener('play',resume)
    v.addEventListener('timeupdate',update)
    update()
    if (!v.paused) resume()
    return () => {
      cancelAnimationFrame(frame)
      v.removeEventListener('play',resume)
      v.removeEventListener('timeupdate',update)
    }
  }, [])

  function seek(e: PointerEvent<HTMLDivElement>) {
    const v = player.current!
    const r = rail.current!.getBoundingClientRect()
    if (v.duration && seeking.current)
      v.currentTime = Math.max(0,Math.min(v.duration - .02, v.duration*(e.clientX-r.left)/r.width))
  }

  return <section id="reel" aria-label="模拟 Instagram Reels">
    <video id="clip" ref={player} muted loop playsInline preload="auto" disablePictureInPicture disableRemotePlayback src={clip}/>
    <div id="shade" />
    <header id="head"><strong>Reels</strong><small>模拟预览</small></header>
    <button id="playArea" aria-label={playing ? '暂停' : '播放'} onClick={()=>setPlaying(p=>!p)}>
      <span id="playMark" hidden={playing}><svg viewBox="0 0 32 32"><path d="M5.8 4.8Q5.8 1.7 8.8 3.3L28 14.3Q31 16 28 17.7L8.8 28.7Q5.8 30.3 5.8 27.2Z"/></svg></span>
    </button>
    <aside id="meta"><div id="author"><img alt="" src={avatar} draggable={false}/><b>slow.bloom</b></div><p>用 5 秒，看一朵太阳花慢慢醒来。</p></aside>
    <div id="scrub" ref={slider} role="slider" aria-label="播放进度" tabIndex={0} aria-valuemin={0} aria-valuemax={5}
      onPointerDown={e=>{ seeking.current=true; e.currentTarget.setPointerCapture(e.pointerId); player.current!.pause(); seek(e) }}
      onPointerMove={seek}
      onLostPointerCapture={()=>{ seeking.current=false; sync() }}
      onKeyDown={e=>{
        if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return
        e.preventDefault()
        const v=player.current!
        v.currentTime=Math.max(0, Math.min((v.duration||5)-.02,v.currentTime+(e.key==='ArrowRight'?.5:-.5)))
      }}>
      <time id="elapsed" ref={elapsed}>0:00</time>
      <div id="rail" ref={rail}><div ref={progress} id="progress"/></div>
      <time id="duration">0:05</time>
    </div>
  </section>
}

function Viewer() {
  const [tab,setTab] = useState<Platform>('ig')
  useEffect(() => allowReposition(document.querySelector<HTMLElement>('.dock')!), [])
  return <GlassTabBar
    items={platforms} aria-label="切换平台" value={tab} onValueChange={setTab}
    surface="clear" lens="liquid" live={tab === 'ig'}
    className={tab === 'x' ? 'dock day' : 'dock'}
    style={{width:'clamp(100px,26.7cqw,116px)'}}>
    <GlassTabBarPanel value="ig"><Reels visible={tab==='ig'}/></GlassTabBarPanel>
    <GlassTabBarPanel value="x"><section id="website" aria-label="X 离线示例"><img src={feed} alt="X 图文浏览示例" draggable={false}/></section></GlassTabBarPanel>
  </GlassTabBar>
}

createRoot(document.getElementById('viewer')!).render(<Viewer/>)
