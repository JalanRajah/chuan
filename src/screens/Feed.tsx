import { useState } from 'react'
import { names, type Post } from '../data/model'
import { photo } from '../data/runtime'
import { Circle, Empty, Filters, Icon, Logo, Network, type Filter } from '../ui'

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
}: {
  post: Post
  marked: boolean
  toggle: () => void
  textOnly: boolean
  detail: () => void
  expand?: boolean
}) {
  const { name, handle, platform, sample } = post
  const text = expand || post.text.length <= 240 ? post.text : post.text.slice(0, 240) + '… 展开'
  return (
    <article className="article">
      <div className="author">
        <div className="portrait">
          {sample ? <img alt="" src={photo(sample.avatar)} /> : <span>{Array.from(name)[0]}</span>}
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
        </span>
        {!textOnly && sample?.image && (
          <img className="post-photo" src={photo(sample.image)} alt={post.text.split('\n')[0]} />
        )}
      </button>
    </article>
  )
}

type Props = {
  demo: boolean
  posts: Post[]
  saved: Set<string>
  textOnly: boolean
  busy: boolean
  connected: boolean
  errors: string[]
  configure: () => void
  add: () => void
  options: () => void
  refresh: () => void
  detail: (post: Post) => void
  toggle: (post: Post) => void
}
export default function Feed(props: Props) {
  const [filter, setFilter] = useState<Filter>('all')
  const posts = props.posts.filter((p) => filter === 'all' || filter === p.platform)
  return (
    <>
      <header className="page-title">
        <h1 className="brand">
          <Logo />
          Chuan
        </h1>
        {props.demo && (
          <button className="demo" onClick={props.configure}>
            示例
          </button>
        )}
        <div className="grow" />
        {!props.demo && props.connected && (
          <Circle icon="refresh" label="刷新动态" onClick={props.refresh} disabled={props.busy} />
        )}
        <Circle icon="add" label="导入链接" onClick={props.add} accent />
      </header>
      <Filters value={filter} change={setFilter}>
        <Circle icon="filter" label="显示设置" onClick={props.options} />
      </Filters>
      {props.errors.map((error) => (
        <button className="notice" key={error} onClick={props.configure}>
          {error}
          <Icon name="next" size={16} />
        </button>
      ))}
      {props.busy && (
        <p role="status" className="end">
          正在读取数据源…
        </p>
      )}
      {posts.map((post) => (
        <Article
          post={post}
          key={post.key}
          textOnly={props.textOnly}
          marked={props.saved.has(post.key)}
          toggle={() => props.toggle(post)}
          detail={() => props.detail(post)}
        />
      ))}
      {!posts.length && !props.busy && (
        <Empty
          icon="sources"
          title={props.connected ? '暂无动态' : '选择你的数据源'}
          hint={
            props.connected
              ? '可以切换平台，或在来源中检查接口。'
              : '配置 Instagram 或 X 的只读接口，也可以先导入链接到收藏。'
          }
          action="管理来源"
          run={props.configure}
        />
      )}
      {posts.length > 0 && (
        <p className="end">{props.demo ? '以上为本机示例' : '已显示本次读取的全部动态'}</p>
      )}
    </>
  )
}
