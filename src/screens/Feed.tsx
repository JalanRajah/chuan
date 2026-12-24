import { memo, useEffect, useLayoutEffect, useRef, useState, type RefObject } from 'react'
import { names, platforms, type Platform, type Post } from '../data/model'
import type { Timeline } from '../data/useFeeds'
import { android, photo } from '../data/runtime'
import { Circle, Empty, Icon, Network, type Filter } from '../ui'
import Video from './Video'

function time(stamp?: number) {
  if (!stamp) return ''
  const date = new Date(stamp)
  return date.getMonth() + 1 + '月' + date.getDate() + '日'
}
export function Article({
  post,
  marked,
  toggle,
  textOnly,
  detail,
  expand = false,
  playback = false,
}: {
  post: Post
  marked: boolean
  toggle: () => void
  textOnly: boolean
  detail: () => void
  expand?: boolean
  playback?: boolean
}) {
  const { name, handle, platform, sample } = post
  const avatar = sample ? photo(sample.avatar) : post.avatar
  const [failedAvatar, setFailedAvatar] = useState<string>()
  const chars = !expand && post.text.length > 240 ? Array.from(post.text) : undefined
  const truncated = chars && chars.length > 240
  const text = truncated ? chars.slice(0, 240).join('').trimEnd() : post.text
  return (
    <article className="article">
      <div className="author">
        <div className="portrait">
          {avatar && failedAvatar !== avatar ? (
            <img alt="" src={avatar} loading="lazy" onError={() => setFailedAvatar(avatar)} />
          ) : (
            <span>{Array.from(name)[0]}</span>
          )}
          <Network platform={platform} />
        </div>
        <div className="grow">
          <h2>{name}</h2>
          <p>
            <span className="sr-only">{names[platform]} </span>
            <span>{handle ? '@' + handle : names[platform]}</span>
            {post.time && (
              <>
                <b>·</b>
                {time(post.time)}
              </>
            )}
          </p>
        </div>
        <Circle
          icon="saved"
          label={marked ? '已收藏，管理收藏' : '收藏动态'}
          selected={marked}
          onClick={toggle}
        />
      </div>
      <button className="post-body" type="button" onClick={detail} disabled={expand}>
        <span className="caption">
          {text.split(/(#[^\s#]+)/g).map((part, i) =>
            part.startsWith('#') ? (
              <span className="topic" key={i}>
                {part}
              </span>
            ) : (
              part
            ),
          )}
          {truncated && (
            <>
              … <span className="topic">展开</span>
            </>
          )}
        </span>
        {!textOnly && sample?.image && (
          <img className="post-photo" src={photo(sample.image)} alt={post.text.split('\n')[0]} />
        )}
        {!textOnly && !post.video && post.media && (
          <img
            key={post.media}
            className="post-photo"
            loading="lazy"
            src={post.media}
            alt=""
            onError={(e) => {
              e.currentTarget.hidden = true
            }}
          />
        )}
      </button>
      {!textOnly && post.video && (
        <Video key={post.video} src={post.video} poster={post.media} enabled={expand || playback} />
      )}
    </article>
  )
}

type Props = {
  demo: boolean
  home: boolean
  timelines: Record<Platform, Timeline | undefined>
  posts: Post[]
  rankedX?: Post[]
  xForYou?: boolean
  filter: Filter
  saved: Set<string>
  textOnly: boolean
  busy: boolean
  connected: boolean
  errors: { platform: Platform; message: string; prompt?: string }[]
  emptySessions: Platform[]
  review: (platform: Platform, prompt?: string, resume?: () => void) => void
  configure: () => void
  detail: (post: Post) => void
  toggle: (post: Post) => void
}

function FeedEnd({
  filter,
  home,
  timelines,
  demo,
  review,
}: Pick<Props, 'home' | 'timelines' | 'demo' | 'review'> & { filter: Filter }) {
  const tail = useRef<HTMLParagraphElement>(null)
  const { ig, x } = timelines
  const enabled = platforms.filter((id) => (filter === 'all' || id === filter) && timelines[id]?.cursor)
  const loading = enabled.some((id) => timelines[id]?.appending)
  const errors = enabled.filter((id) => timelines[id]?.moreError)
  useEffect(() => {
    const node = tail.current
    if (!home || !node) return
    const sources = [filter !== 'x' && ig, filter !== 'ig' && x]
    let lastY = window.scrollY
    const check = () => {
      if (document.hidden || !node.isConnected) return
      const near = node.getBoundingClientRect().top <= innerHeight + Math.min(380, innerHeight * 0.6)
      const movingDown = window.scrollY > lastY
      lastY = window.scrollY
      if (!near || (!movingDown && document.documentElement.scrollHeight > innerHeight + 1)) return
      for (const source of sources) {
        if (
          source &&
          source.cursor &&
          !source.loading &&
          !source.appending &&
          !source.moreError &&
          !source.error
        )
          source.loadMore()
      }
    }
    const observer = new IntersectionObserver(check, { rootMargin: '0px 0px 380px' })
    observer.observe(node)
    window.addEventListener('scroll', check, { passive: true })
    document.addEventListener('visibilitychange', check)
    return () => {
      observer.disconnect()
      window.removeEventListener('scroll', check)
      document.removeEventListener('visibilitychange', check)
    }
  }, [home, filter, ig, x])
  return (
    <p className="end" ref={tail} aria-live="polite">
      {demo ? (
        '以上为本机示例'
      ) : loading ? (
        '正在加载更多…'
      ) : errors.length ? (
        errors.map((id) => {
          const { moreError, morePrompt, loadMore } = timelines[id]!
          return (
            <button key={id} onClick={morePrompt ? () => review(id, morePrompt, loadMore) : loadMore}>
              {names[id]} · {moreError} · {morePrompt ? '点击查看' : '点击重试'}
            </button>
          )
        })
      ) : enabled.length ? (
        <button onClick={() => enabled.forEach((id) => timelines[id]?.loadMore())}>加载更多</button>
      ) : (
        '已显示本次读取的全部动态'
      )}
    </p>
  )
}

type FeedActions = Pick<Props, 'toggle' | 'detail'>

// Pagination keeps the original post objects. Only new or changed rows need to
// render, but a click must always use the latest bookmark state.
const FeedRow = memo(function FeedRow({
  post,
  marked,
  textOnly,
  playback,
  actions,
}: {
  post: Post
  marked: boolean
  textOnly: boolean
  playback: boolean
  actions: RefObject<FeedActions>
}) {
  return (
    <Article
      post={post}
      marked={marked}
      textOnly={textOnly}
      playback={playback}
      toggle={() => actions.current.toggle(post)}
      detail={() => actions.current.detail(post)}
    />
  )
})

export default function Feed(props: Props) {
  const { toggle, detail } = props
  const actions = useRef({ toggle, detail })
  useLayoutEffect(() => {
    actions.current = { toggle, detail }
  }, [toggle, detail])
  const { filter } = props
  const errors = props.errors.filter((item) => filter === 'all' || item.platform === filter)
  const posts =
    filter === 'x' && props.rankedX
      ? props.rankedX
      : props.posts.filter((p) => filter === 'all' || filter === p.platform)
  const empty =
    filter === 'all'
      ? props.emptySessions.length === 1 && !props.errors.length
        ? props.emptySessions[0]
        : undefined
      : props.emptySessions.find((id) => id === filter)
  const emptyRecommendations = empty === 'x' && props.xForYou
  return (
    <>
      {errors.map(({ platform, message, prompt }) => (
        <button
          className="notice"
          key={platform}
          onClick={prompt ? () => props.review(platform, prompt) : props.configure}
        >
          {message}
          {prompt && ' · 点击查看'}
          <Icon name="next" size={16} />
        </button>
      ))}
      {props.busy && !posts.length && (
        <p role="status" className="end">
          正在读取数据源…
        </p>
      )}
      {posts.length > 0 && (
        <div data-glass-stack="">
          {posts.map((post) => (
            <FeedRow
              key={post.key}
              post={post}
              playback={props.home}
              textOnly={props.textOnly}
              marked={props.saved.has(post.key)}
              actions={actions}
            />
          ))}
        </div>
      )}
      {!posts.length && !props.busy && empty && (
        <Empty
          icon="sources"
          title={emptyRecommendations ? 'X 暂无推荐帖子' : names[empty] + ' 关注页暂无帖子'}
          hint={
            emptyRecommendations
              ? '可以打开 X 首页查看推荐内容，然后返回刷新。'
              : '可以在平台首页查看“正在关注”，然后返回刷新。'
          }
          action={'打开 ' + names[empty] + ' 首页'}
          run={() => props.review(empty)}
        />
      )}
      {!posts.length && !props.busy && !empty && (
        <Empty
          icon="sources"
          title={props.connected ? '暂无动态' : '选择你的数据源'}
          hint={
            props.connected
              ? '可以切换平台，或在来源中检查连接。'
              : android
                ? '在来源中登录 Instagram 或 X，查看动态。'
                : '配置 Instagram 或 X 的只读接口，也可以先导入链接到收藏。'
          }
          action="管理来源"
          run={props.configure}
        />
      )}
      {posts.length > 0 && (
        <FeedEnd
          filter={filter}
          home={props.home}
          timelines={props.timelines}
          demo={props.demo}
          review={props.review}
        />
      )}
    </>
  )
}
