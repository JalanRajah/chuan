import { useEffect, useRef } from 'react'
import { ArrowLeft, ChevronLeft, Ellipsis, Play, X } from 'lucide-react'
import { AccountAvatar } from './AccountPicker'
import { PostLayout } from './XFeed'
import { Mark } from './XPostActions'
import type { LivePost, Reader } from './live'
import type { Profile } from './previewAccounts'

function Photo({ src, face = false }: { src: string; face?: boolean }) {
  return <img src={src} referrerPolicy="no-referrer" loading={face ? 'eager' : 'lazy'}
    draggable={false} alt="" onError={e => { e.currentTarget.hidden = true }} />
}

function Item({ item, open }: { item: LivePost; open?: () => void }) {
  const face = <div className="portrait live-face">
    <span>{Array.from(item.name)[0]}</span>
    {item.avatar && <Photo src={item.avatar} face />}
  </div>
  const content = <>
    {item.body && <p>{item.body}</p>}
    {(item.photos.length > 0 || item.video) && (
      <div className={'post-media live-media' + (item.photos.length > 1 ? ' photo-pair' : '')}
        data-size={item.photos.length}>
        {item.photos.map(src => <Photo key={src} src={src} />)}
        {item.video && <span className="live-play"><Play size={20} fill="currentColor" /></span>}
      </div>
    )}
  </>
  if (!open) return <PostLayout card={{ ...item, face }} age="" more={null}>
    <div className="live-post">{content}</div>
  </PostLayout>
  return <PostLayout card={{ ...item, face }} age={item.age}
    more={<button type="button" aria-label="查看原帖" className="x-more" onClick={open}><Ellipsis size={19} /></button>}>
    <button type="button" className="live-post" aria-label="打开 X 原帖" onClick={open}>{content}</button>
    <div className="x-post-actions" role="group" aria-label="原帖数据">
      <button type="button" aria-label="查看回复" onClick={open}><Mark kind="reply" />{item.counts[0]}</button>
      <button type="button" disabled aria-label="转发"><Mark kind="repost" />{item.counts[1]}</button>
      <button type="button" disabled aria-label="喜欢" className="x-like" aria-pressed={item.liked}><Mark kind="like" fill={item.liked} />{item.counts[2]}</button>
      <button type="button" disabled aria-label="浏览量"><Mark kind="views" />{item.counts[3]}</button>
      <button type="button" disabled className="x-icon" aria-label="书签"><Mark kind="bookmark" fill={item.bookmarked} /></button>
      <button type="button" disabled className="x-icon" aria-label="分享"><Mark kind="share" /></button>
    </div>
  </PostLayout>
}

export function LiveFeed({ reader, view, profile, active, back }: {
  reader: Reader; view: string; profile?: Profile; active: boolean; back: () => void
}) {
  const feed = useRef<HTMLElement>(null)
  const own = view === 'profile'
  const history = view === 'history'
  const timeline = !own && !history
  const term = reader.query.trim().toLowerCase()
  const items = (history ? Array.from(reader.history.values()).reverse() : reader.rows)
    .filter(item => (!own || (profile?.label && item.handle.toLowerCase() === profile.label.toLowerCase()))
      && (!term || [item.name, item.handle, item.body].join(' ').toLowerCase().includes(term)))
  useEffect(() => {
    const root = feed.current
    if (!active || !timeline || !root || reader.page?.surface !== 'feed') return
    const byId = new Map(reader.rows.map(item => [item.id, item]))
    const visits = new IntersectionObserver(entries => {
      for (const entry of entries.reverse()) {
        const id = (entry.target as HTMLElement).dataset.post!
        const item = byId.get(id)
        if (entry.isIntersecting && item && !document.hidden) {
          reader.history.delete(id)
          reader.history.set(id, item)
        }
      }
    }, { root, threshold: .5 })
    for (const row of root.querySelectorAll('article[data-post]')) visits.observe(row)
    const more = new IntersectionObserver(entries => {
      if (entries.some(entry => entry.isIntersecting)) reader.send('more')
    }, { root, rootMargin: '0px 0px 240px' })
    const end = root.querySelector('.live-sentinel')
    if (end) more.observe(end)
    return () => { visits.disconnect(); more.disconnect() }
  }, [reader.rows, reader.end, active, view, term, reader.page?.surface])
  return <section className="x-reading scroller live-reading" data-view={view} aria-label="X 账号时间线" ref={feed}>
    {own && profile && <div className="x-bio">
      <AccountAvatar site="x" profile={profile} />
      <h1>{profile.name}</h1><span>{profile.label}</span>
    </div>}
    {term && <button type="button" className="live-clear" onClick={() => reader.setQuery('')}>
      {reader.query}<X size={16} /></button>}
    {items.map(item => <Item key={item.id} item={item} open={() => reader.send('post', { id: item.id })} />)}
    {!items.length && (term || !timeline) && <p className="x-empty">
      {term ? '已加载的帖子中没有匹配内容' : history ? '还没有浏览记录' : '当前时间线中没有此账号的帖子'}
    </p>}
    {timeline && !term && items.length > 0 && !reader.end && <div className="live-sentinel" />}
    {timeline && !term && reader.noFollowing && <div className="live-retry">
      <span>暂无关注动态</span>
      <button type="button" onClick={back}>返回为你推荐</button>
    </div>}
    {timeline && !term && reader.end && <div className="live-retry">
      <button type="button" onClick={() => {
        reader.setEnd('')
        if (items.length) reader.send('more')
        else reader.send('action', { id: reader.timeline })
      }}>
        {reader.end} · 重试
      </button>
      {!items.length && <button type="button" onClick={() => reader.send('official')}>查看 X 页面</button>}
    </div>}
  </section>
}

export function SiteControls({ reader }: { reader: Reader }) {
  const page = reader.page
  if (page?.surface === 'error') return <div className="live-error" role="alert">
    {page.error}
    <button type="button" onClick={() => reader.send('retry')}>重试</button>
    <button type="button" onClick={() => reader.send('close')}>返回</button>
  </div>
  // X already provides a sticky Post header and an accessible Back control.
  if (!page || !reader.header || page.surface === 'post') return null
  if (page.surface === 'opening') {
    const item = reader.rows.find(post => post.id === page.openingId) ?? reader.history.get(page.openingId ?? '')
    return <>
      <div className="live-header live-post-header">
        <button type="button" aria-label="返回" onClick={() => reader.send('close')}><ChevronLeft size={19} /></button>
        <strong>Post</strong>
      </div>
      <section className="x-reading live-reading live-opening" aria-label="帖子" aria-busy="true">
        {item && <Item item={item} />}
      </section>
    </>
  }
  return <div className="live-header">
    <button type="button" aria-label="返回" onClick={() => reader.send('close')}><ArrowLeft size={22} /></button>
    <strong>{page.host}</strong>
    {page.surface === 'login' && <button type="button" onClick={() => reader.send('done')}>完成</button>}
  </div>
}
