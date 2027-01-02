import { useEffect, useRef, type ReactNode } from 'react'
import { AccountAvatar } from './AccountPicker'
import type { Profile } from './previewAccounts'
import { createReadingHistory, type PostId, type XView } from './xTimeline'
import { authors, byline, followedPosts, followingDelta, recommendations, type ItemId } from './xInteractions'
import { ActionRow, MoreButton, usePostActions, type PostCard, type PostControls } from './XPostActions'
import alps from './media/alps.webp'
import forest from './media/avatar.jpg'
import earth from './media/iss040e090540.jpg'
import rise from './media/as08-14-2383.jpg'
import surface from './media/as11-40-5903.jpg'
import tokyo from './media/tokyo.webp'
import kyoto from './media/kyoto.webp'
import ocean from './media/ocean.png'
import sea from './media/sea.jpg'

const faces = {
  night: (
    <svg viewBox="0 0 40 40" width="40" aria-hidden="true">
      <circle cx="20" cy="20" r="10" fill="#4b97f6" />
      <path d="M10 20C-7 36 39 23 32 14M7 26l25-12" fill="none" stroke="#f6fbff" strokeWidth="1.5" />
      <circle cx="29" cy="7" r="1.5" fill="#ffdd90" />
      <circle cx="9" cy="10" r="1" fill="white" />
    </svg>
  ),
  day: (
    <svg viewBox="0 0 40 40" width="40" aria-hidden="true">
      <circle cx="20" cy="19" r="11" fill="#fa7447" />
      <path d="m0 35 11-17 3 5 5-9 10 11 4-4 9 9v10H0Z" fill="#3c5670" />
      <path d="m0 29 8-2 8 2 13-4 13 5v10H0Z" fill="#112d48" />
      <path d="m14 23 5-9 4 5-3-1-1 2-2-1Z" fill="white" />
    </svg>
  ),
  film: (
    <svg viewBox="0 0 40 40" width="40" aria-hidden="true">
      <rect x="6" y="11" width="28" height="19" rx="5" fill="#146f75" />
      <circle cx="20" cy="21" r="6" fill="#b9eae7" />
      <circle cx="20" cy="21" r="4" fill="#146f75" />
    </svg>
  ),
  walker: <img src={sea} alt="" />,
}

type Photo = { image: string; alt: string }
type Post = Photo & { second?: Photo; age: string; text: string; topic?: string }
type Card = PostCard & Post
const posts: Record<PostId, Post> = {
  orbit: {
    age: '9 分钟', image: earth, alt: '从国际空间站俯瞰夜色里的地球，城市灯光连成海岸线',
    text: '从空间站回看地球，才发现城市的灯光把海岸线描得这么清楚。',
  },
  apollo: {
    age: '27 分钟', image: rise, alt: '从月球看地出',
    second: { image: surface, alt: '站在月面的宇航员' },
    text: '一张地球，一位宇航员。更喜欢哪张？', topic: '#阿波罗计划',
  },
  night: {
    age: '1 小时', image: tokyo, alt: '夜晚的东京街头',
    text: '新月前后，适合去远离城市的地方拍星空。\n出发前，记得先看一眼云量预报。',
  },
  kyoto: {
    age: '2 小时', image: kyoto, alt: '傍晚时分的小路与八坂塔',
    text: '京都，八坂塔。天还没黑，沿街的灯就亮了。',
  },
  wave: {
    age: '4 小时', image: ocean, alt: '海浪与冲浪者',
    text: '远看像一条白线，放大才看见浪里的人。',
  },
  harbour: {
    age: '3 分钟', image: sea, alt: '清晨海面上的浪',
    text: '绕去海边走了一圈。风比昨天小，能听见石子被浪卷回去的声音。',
  },
  lanterns: {
    age: '12 分钟', image: kyoto, alt: '京都暮色中的街巷',
    text: '在这条坡道等了十分钟，终于拍到灯笼刚亮、天空还带着蓝色的那一刻。',
  },
  ridge: {
    age: '21 分钟', image: alps, alt: '晨光中的阿尔卑斯山脊',
    text: '昨晚住在山屋。清晨拉开窗帘，对面的山尖已经亮了。',
  },
}

function timelineCard(id: PostId): Card {
  const author = byline[id]
  const [name, handle] = authors[author]
  const face = <div className={'portrait ' + author}>{faces[author]}</div>
  return { ...posts[id], id, name, handle, face }
}

export function PostLayout({ card, age, more, children }: {
  card: { id: string; face: ReactNode; name: string; handle: string }; age: string; more: ReactNode; children: ReactNode
}) {
  return (
    <article data-post={card.id}>
      <div className="entry">
        {card.face}
        <div className="writing">
          <div className="attribution">
            <strong>{card.name}</strong>
            <span className="x-handle">{card.handle}</span>
            {age && <span>· {age}</span>}
            {more}
          </div>
          {children}
        </div>
      </div>
    </article>
  )
}

function Entry({ card, ui, viewed }: { card: Card; ui: PostControls; viewed?: number }) {
  const age = viewed === undefined ? card.age : new Date(viewed).toTimeString().slice(0, 5) + ' 看过'
  return (
    <PostLayout card={card} age={age} more={<MoreButton post={card} ui={ui} />}>
      <p>{card.text}</p>
      {card.topic && <p className="topic">{card.topic}</p>}
      <div className={card.second ? 'post-media photo-pair' : 'post-media'}>
        <img src={card.image} alt={card.alt} draggable={false} />
        {card.second && <img src={card.second.image} alt={card.second.alt} draggable={false} />}
      </div>
      <ActionRow post={card} ui={ui} />
    </PostLayout>
  )
}

const profiles = [
  { cover: ocean, bio: '在海边生活，拍浪，也拍等浪的人。', following: 128, followers: 737,
    text: '早上六点，海岸线已经很热闹了。', image: sea, alt: '海浪' },
  { cover: alps, bio: '徒步，露营，记录沿途的山和树。', following: 94, followers: 526,
    text: '从山脊往下走，云散了，阳光也进了树林。', image: forest, alt: '林间植物' },
  { cover: tokyo, bio: '用相机收集城市里日落后的十分钟。', following: 206, followers: 918,
    text: '傍晚回到八坂塔，灯下的巷子很安静。', image: kyoto, alt: '八坂塔下的街道' },
]

function profileDetails(profile: Profile) {
  const index = profile.handle === '@adam.marsh' ? 1 : profile.handle === '@priya' ? 2 : profile.sampleImage ?? 0
  return profiles[index % profiles.length]
}

function profileCard(profile: Profile): Card {
  const face = <div className="portrait"><AccountAvatar site="x" profile={profile} /></div>
  return { ...profileDetails(profile), id: 'profile', name: profile.name, handle: profile.handle, age: '昨天', face }
}

function ProfilePage({ profile, ui }: { profile: Profile; ui: PostControls }) {
  const details = profileDetails(profile)
  return (
    <>
      <img className="x-banner" src={details.cover} alt="" draggable={false} />
      <div className="x-bio">
        <AccountAvatar site="x" profile={profile} />
        <h1>{profile.name}</h1>
        <span>{profile.handle}</span>
        <p>{details.bio}</p>
        <div className="x-counts">
          <span><b>{details.following + followingDelta(ui.state)}</b> 正在关注</span>
          <span><b>{details.followers}</b> 关注者</span>
        </div>
      </div>
      <Entry card={profileCard(profile)} ui={ui} />
    </>
  )
}

const readingHistory = createReadingHistory()
const labels = { 'for-you': 'X 图文示例', following: 'X 正在关注', history: 'X 浏览历史', profile: 'X 个人资料' }

export function XFeed({ view = 'for-you', active, profile }: {
  view?: XView; active: boolean; profile?: Profile
}) {
  const feed = useRef<HTMLElement>(null)
  const handle = profile?.handle ?? ''
  const lookup = (id: ItemId) => id === 'profile' ? profileCard(profile!) : timelineCard(id)
  const { controls: ui, overlay } = usePostActions(active, profile, lookup)
  const timeline = view === 'following' ? followedPosts(ui.state)
    : view === 'for-you' ? recommendations(typeof location === 'undefined' ? '' : location.search) : []
  useEffect(() => {
    const root = feed.current
    if (!active || !root || view === 'profile' || view === 'history') return
    const observer = new IntersectionObserver(entries => {
      if (document.hidden) return
      const visible = entries.filter(entry => entry.isIntersecting && entry.intersectionRatio >= .5)
      // If several posts enter together, keep the topmost one first.
      for (const entry of visible.sort((a, b) => b.boundingClientRect.top - a.boundingClientRect.top)) {
        const id = (entry.target as HTMLElement).dataset.post as PostId
        readingHistory.record(handle, id, Date.now())
      }
    }, { root, threshold: .5 })
    for (const post of root.querySelectorAll('article[data-post]')) observer.observe(post)
    return () => observer.disconnect()
  }, [view, handle, active, ui.state.following])

  const visits = view === 'history' ? readingHistory.read(handle) : []
  return (
    <>
      <section className="x-reading scroller" data-view={view} aria-label={labels[view]} ref={feed}>
        {view === 'profile' && (profile ? <ProfilePage profile={profile} ui={ui} /> : <p className="x-empty">尚未选择 X 账号</p>)}
        {view === 'history' && (visits.length
          ? visits.map(visit => <Entry key={visit.id} card={timelineCard(visit.id)} viewed={visit.time} ui={ui} />)
          : <p className="x-empty">还没有浏览记录</p>)}
        {view === 'following' && !timeline.length && <p className="x-empty">关注账号后，帖子会显示在这里</p>}
        {timeline.map(id => <Entry key={id} card={timelineCard(id)} ui={ui} />)}
      </section>
      {overlay}
    </>
  )
}
