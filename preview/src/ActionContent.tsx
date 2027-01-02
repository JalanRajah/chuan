import { useEffect, useRef, useState } from 'react'
import { HugeiconsIcon } from '@hugeicons/react'
import ArrowLeft02Icon from '@hugeicons/core-free-icons/ArrowLeft02Icon'
import PlayIcon from '@hugeicons/core-free-icons/PlayIcon'
import type { SectionAction } from './platform'
import type { Profile } from './previewAccounts'
import { XFeed } from './XFeed'
import { sections, type Photo } from './sectionData'
import surf from './media/ocean.png'
import sea from './media/sea.jpg'
import forest from './media/avatar.jpg'
import alps from './media/alps.webp'
import kyoto from './media/kyoto.webp'
import tokyo from './media/tokyo.webp'
import earth from './media/iss040e090540.jpg'
import moon from './media/as08-14-2383.jpg'
import astronaut from './media/as11-40-5903.jpg'
import clip from './media/clip.mp4'

const photos = { surf, sea, forest, alps, kyoto, tokyo, earth, moon, astronaut }
const stories = [
  ['kyoto', 'after.ten', '灯亮了，天还没黑。'],
  ['astronaut', 'orbit.note', '从这里看，地球是一颗蓝色的星。'],
  ['tokyo', 'slow.lens', '城市的第二种颜色。'],
] as const
const mosaic: Photo[] = ['tokyo', 'astronaut', 'moon', 'alps', 'surf', 'kyoto', 'forest', 'sea', 'earth']

function Stories() {
  const [index, setIndex] = useState(0)
  const [picture, name, caption] = stories[index]
  return (
    <div className="story-view">
      <img className="story-media" src={photos[picture]} alt={caption} />
      <div className="story-steps" aria-hidden="true">
        {stories.map(([id], n) => <i key={id} data-seen={n <= index || undefined} />)}
      </div>
      <button aria-label="上一条快拍" onClick={() => setIndex((index + stories.length - 1) % stories.length)} />
      <button aria-label="下一条快拍" onClick={() => setIndex((index + 1) % stories.length)} />
      <div className="story-caption" aria-live="polite"><strong>{name}</strong><p>{caption}</p></div>
    </div>
  )
}

function VideoPage({ active }: { active: boolean }) {
  const video = useRef<HTMLVideoElement>(null)
  const [playing, setPlaying] = useState(true)
  useEffect(() => {
    const player = video.current!
    function sync() {
      if (!active || !playing || document.hidden) player.pause()
      else player.play().catch(error => {
        if (error.name === 'NotAllowedError') setPlaying(false)
      })
    }
    sync()
    document.addEventListener('visibilitychange', sync)
    return () => {
      document.removeEventListener('visibilitychange', sync)
      player.pause()
    }
  }, [active, playing])
  return (
    <div className="story-view">
      <video className="story-media" ref={video} src={clip} muted playsInline loop disablePictureInPicture />
      <button aria-label={playing ? '暂停' : '播放'} onClick={() => setPlaying(!playing)}>
        {!playing && <HugeiconsIcon icon={PlayIcon} aria-hidden="true" size={46} />}
      </button>
      <div className="story-caption">
        <strong>may.flowers</strong>
        <p>把一整个春天放进五秒钟。</p>
      </div>
    </div>
  )
}

type Props = {
  action: SectionAction
  profile?: Profile
  active: boolean
  back: () => void
}

// The destination lives inside its own tab. The home feed stays mounted below
// it, so Back doesn't reload a video or lose the reader's scroll offset.
export function ActionContent({ action, active, profile, back }: Props) {
  const page = sections[action.id]
  return (
    <section className="section-view" data-section={action.id} aria-label={action.label}>
      <button className="section-back" aria-label="返回当前平台首页" onClick={back}>
        <HugeiconsIcon icon={ArrowLeft02Icon} size={19} strokeWidth={1.8} aria-hidden="true" />
        <span>{action.label}</span>
      </button>
      {page.layout === 'x' && <XFeed key={profile?.handle} view={page.view} profile={profile} active={active} />}
      {page.layout === 'stories' && <Stories />}
      {page.layout === 'video' && <VideoPage active={active} />}
      {page.layout === 'explore' && (
        <div className="scroller explore-grid">
          {mosaic.map(photo => <img key={photo} src={photos[photo]} alt="" />)}
        </div>
      )}
      {'lead' in page && (
        <div className="scroller section-list">
          <div className="section-lead" data-photo="">
            <img src={photos[page.lead[0]]} alt="" />
            <div><h1>{page.lead[1]}</h1><p>{page.lead[2]}</p></div>
          </div>
          <div className="section-entries" data-layout={page.layout}>
            {page.entries.map(([photo, title, detail]) => (
              <article key={title}>
                <img src={photos[photo]} alt="" />
                <div><h2>{title}</h2><p>{detail}</p></div>
              </article>
            ))}
          </div>
        </div>
      )}
    </section>
  )
}
