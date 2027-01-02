import { useEffect, useLayoutEffect, useRef, useState, useSyncExternalStore, type ReactNode } from 'react'
import { createPortal } from 'react-dom'
import { Bookmark, Copy, Link2, PencilLine, Share, UserMinus, UserPlus } from 'lucide-react'
import { AccountAvatar } from './AccountPicker'
import type { Profile } from './previewAccounts'
import {
  byline, createXActivity, formatCount, postCounts, postLink, reactionFor, textLimit, type ItemId,
} from './xInteractions'

export type PostCard = {
  id: ItemId
  name: string
  handle: string
  face: ReactNode
  text: string
  image?: string
  alt?: string
}
type Panel = 'more' | 'unfollow' | 'reply' | 'repost' | 'quote' | 'views' | 'share' | 'saved'
type Popup = { panel: Panel; post: PostCard }
type Notice = { text: string; saved?: PostCard }
const activity = createXActivity()

export function usePostActions(active: boolean, profile: Profile | undefined, lookup: (id: ItemId) => PostCard) {
  const handle = profile?.handle ?? ''
  const read = () => activity.read(handle)
  const state = useSyncExternalStore(activity.subscribe, read, read)
  const [popup, setPopup] = useState<Popup | null>(null)
  const [notice, setNotice] = useState<Notice | null>(null)
  useEffect(() => {
    if (!notice) return
    const timeout = window.setTimeout(() => setNotice(null), 2600)
    return () => window.clearTimeout(timeout)
  }, [notice])
  useEffect(() => {
    setPopup(null)
    setNotice(null)
  }, [active, handle])

  function open(panel: Panel, post: PostCard) {
    setNotice(null)
    setPopup({ panel, post })
  }
  function close(message?: string) {
    setPopup(null)
    if (message) setNotice({ text: message })
  }
  function update(event: Parameters<typeof activity.update>[1]) {
    activity.update(handle, event)
  }
  function bookmark(post: PostCard) {
    const removing = reactionFor(state, post.id).bookmarked
    update({ kind: 'bookmarked', id: post.id })
    if (!popup) setNotice(removing ? { text: '已从书签中移除' } : { text: '已添加到书签', saved: post })
  }
  const controls = { state, update, open, close, bookmark }
  const host = active && (notice || popup) && typeof document !== 'undefined' && document.getElementById('viewer')
  const overlay = host ? createPortal(
    popup ? <PostDialog {...popup} ui={controls} lookup={lookup} profile={profile} /> :
    notice && <div className="x-notice" role="status">
      {notice.text}
      {notice.saved && <button onClick={() => open('saved', notice.saved!)}>查看</button>}
    </div>,
    host
  ) : null
  return { controls, overlay }
}
export type PostControls = ReturnType<typeof usePostActions>['controls']

// Draw the six mobile actions on the same 24-unit grid. Selected hearts and bookmarks fill in.
const paths = {
  reply: 'M21.4 10.9c0-4.9-4-8.1-9.4-8.1S2.6 6.1 2.6 11c0 4.6 3.5 7.6 8.5 7.9v3c5.9-2.6 10.3-6 10.3-11Z',
  repost: 'M2 8.3 6.1 4l4 4.3M6.1 4.8v12.1c0 1.6 1 2.7 2.6 2.7h4.1M22 15.7 17.9 20l-4-4.3m4 3.5V7.1c0-1.6-1-2.7-2.6-2.7h-4.1',
  like: 'M12 21C9.9 19.6 2.4 14.8 2.4 8.9c0-3.4 2.2-5.6 5.2-5.6 2.1 0 3.6 1.2 4.4 2.9.8-1.7 2.3-2.9 4.4-2.9 3 0 5.2 2.2 5.2 5.6 0 5.9-7.5 10.7-9.6 12.1Z',
  views: 'M4.5 11v9M9.5 4v16M14.5 9v11M19.5 13v7',
  bookmark: 'M4.6 5.2c0-1.5 1-2.4 2.5-2.4h9.8c1.5 0 2.5.9 2.5 2.4v16L12 16.7l-7.4 4.5Z',
  share: 'M12 15V2.8m-4.8 4.8L12 2.8l4.8 4.8M3 13.3v4.9c0 1.6 1 2.6 2.7 2.6h12.6c1.7 0 2.7-1 2.7-2.6v-4.9',
}

export function Mark({ kind, fill = false }: { kind: keyof typeof paths; fill?: boolean }) {
  return <svg aria-hidden="true" viewBox="0 0 24 24" fill={fill ? 'currentColor' : 'none'}
    stroke="currentColor" strokeWidth={kind === 'views' ? 2.1 : 1.85}
    strokeLinecap={kind === 'views' ? 'square' : 'round'} strokeLinejoin="round">
    <path d={paths[kind]} />
  </svg>
}

export function MoreButton({ post, ui }: { post: PostCard; ui: PostControls }) {
  return <button className="x-more" aria-label="更多" aria-haspopup="dialog" onClick={() => ui.open('more', post)}>
    <svg aria-hidden="true" viewBox="0 0 24 24" fill="currentColor">
      {[5, 12, 19].map(cx => <circle key={cx} cx={cx} cy="12" r="1.6" />)}
    </svg>
  </button>
}

export function ActionRow({ post, ui }: { post: PostCard; ui: PostControls }) {
  const { id } = post
  const flags = reactionFor(ui.state, id)
  const count = postCounts(id, flags)
  return (
    <div className="x-post-actions" role="group" aria-label="帖子操作">
      <button aria-label={'回复，' + count.replies} aria-haspopup="dialog" onClick={() => ui.open('reply', post)}>
        <Mark kind="reply" />{formatCount(count.replies)}
      </button>
      <button className="x-repost" aria-label={'转发，' + count.reposts} aria-haspopup="dialog"
        aria-pressed={flags.reposted} onClick={() => ui.open('repost', post)}>
        <Mark kind="repost" />{formatCount(count.reposts)}
      </button>
      <button className="x-like" aria-label={'喜欢，' + count.likes} aria-pressed={flags.liked}
        onClick={() => ui.update({ kind: 'liked', id })}>
        <Mark kind="like" fill={flags.liked} />{formatCount(count.likes)}
      </button>
      <button className="x-icon" aria-label={'浏览量，' + count.views} aria-haspopup="dialog" onClick={() => ui.open('views', post)}>
        <Mark kind="views" />
      </button>
      <button className="x-icon" aria-label="收藏到书签" aria-pressed={flags.bookmarked} onClick={() => ui.bookmark(post)}>
        <Mark kind="bookmark" fill={flags.bookmarked} />
      </button>
      <button className="x-icon" aria-label="分享" aria-haspopup="dialog" onClick={() => ui.open('share', post)}>
        <Mark kind="share" />
      </button>
    </div>
  )
}

const titles: Record<Panel, string> = {
  more: '更多选项', unfollow: '取消关注', reply: '回复', repost: '转发',
  quote: '引用', views: '浏览量', share: '分享帖子', saved: '书签',
}

function PostDialog({ panel, post, ui, profile, lookup }: Popup & {
  ui: PostControls; profile?: Profile; lookup: (id: ItemId) => PostCard
}) {
  const root = useRef<HTMLDivElement>(null)
  const trigger = useRef<HTMLElement | null>(null)
  const from = useRef(0)
  const composing = panel === 'reply' || panel === 'quote'
  const item = reactionFor(ui.state, post.id)
  const author = post.id === 'profile' ? null : byline[post.id]
  const follows = author && ui.state.following.has(author)
  const saved = (Object.keys(ui.state.items) as ItemId[]).filter(id => ui.state.items[id]!.bookmarked)

  useLayoutEffect(() => {
    const reader = document.querySelector<HTMLElement>('.reader-page')
    trigger.current = document.activeElement as HTMLElement | null
    reader?.setAttribute('inert', '')
    return () => {
      reader?.removeAttribute('inert')
      if (trigger.current?.isConnected) trigger.current.focus({ preventScroll: true })
    }
  }, [])
  useLayoutEffect(() => {
    const node = root.current!
    const target = node.querySelector('textarea') ?? node
    target.focus({ preventScroll: true })
    const viewport = window.visualViewport
    if (!viewport || !composing) return
    function fit() {
      const screen = node.parentElement!.getBoundingClientRect()
      node.style.top = Math.max(0, viewport!.offsetTop - screen.top) + 'px'
      node.style.bottom = Math.max(0, screen.bottom - viewport!.offsetTop - viewport!.height) + 'px'
    }
    fit()
    viewport.addEventListener('resize', fit)
    viewport.addEventListener('scroll', fit)
    return () => {
      viewport.removeEventListener('resize', fit)
      viewport.removeEventListener('scroll', fit)
    }
  }, [panel, composing])

  const cancel = () => ui.close()
  return (
    <div className="x-popup" ref={root} role="dialog" aria-label={titles[panel]} aria-modal="true"
      tabIndex={-1} onClick={e => { if (e.target === e.currentTarget) cancel() }}
      onKeyDown={e => {
        if (e.nativeEvent.isComposing) return
        if (e.key === 'Escape') {
          e.preventDefault()
          e.stopPropagation()
          cancel()
        } else if (e.key === 'Tab') {
          const buttons = e.currentTarget.querySelectorAll<HTMLElement>('button:not(:disabled), textarea, input')
          const first = buttons[0], last = buttons[buttons.length - 1]
          if (e.target === e.currentTarget || e.target === (e.shiftKey ? first : last)) {
            e.preventDefault()
            ;(e.shiftKey ? last : first).focus()
          }
        }
      }}>
      {panel === 'reply' || panel === 'quote' ? (
        <Composer post={post} kind={panel} profile={profile} ui={ui} />
      ) : (
        <div className="x-panel" key={panel}>
          <div className="x-grip" aria-hidden="true"
            onPointerDown={e => { e.currentTarget.setPointerCapture(e.pointerId); from.current = e.clientY }}
            onPointerUp={e => { if (e.clientY - from.current > 36) cancel() }} />
          {panel === 'more' && <>
            {author && <button className="x-option" onClick={() => {
              if (follows) return ui.open('unfollow', post)
              ui.update({ kind: 'follow', author })
              ui.close('已关注 ' + post.handle)
            }}>{follows ? <UserMinus /> : <UserPlus />}{follows ? '取消关注 ' : '关注 '}{post.handle}</button>}
            <button className="x-option" onClick={() => ui.open('saved', post)}><Bookmark />查看书签</button>
            <button className="x-option" onClick={() => ui.open('share', post)}><Mark kind="share" />分享帖子</button>
          </>}
          {panel === 'unfollow' && author && <div className="x-explain">
            <h2>取消关注 {post.handle}？</h2>
            <p>此账号的帖子将不再出现在「正在关注」中。</p>
            <button className="x-confirm" onClick={() => {
              ui.update({ kind: 'follow', author })
              ui.close('已取消关注 ' + post.handle)
            }}>取消关注</button>
          </div>}
          {panel === 'repost' && <>
            <button className="x-option" onClick={() => {
              ui.update({ kind: 'reposted', id: post.id })
              ui.close(item.reposted ? '已撤销转发' : '已转发')
            }}><Mark kind="repost" />{item.reposted ? '撤销转发' : '转发'}</button>
            <button className="x-option" onClick={() => ui.open('quote', post)}><PencilLine />引用</button>
          </>}
          {panel === 'views' && <div className="x-explain">
            <h2>{postCounts(post.id, item).views.toLocaleString('zh-CN')} 次浏览</h2>
            <p>浏览量表示这条帖子被查看的总次数，同一人可以多次查看。这里显示的是示例数据。</p>
          </div>}
          {panel === 'share' && <ShareOptions post={post} close={ui.close} />}
          {panel === 'saved' && <div className="x-saved">
            <h2>书签</h2>
            {!saved.length && <p>还没有收藏的帖子</p>}
            {saved.map(id => {
              const card = lookup(id)
              return <div className="x-saved-post" key={id}>
                {card.image && <img src={card.image} alt={card.alt} />}
                <div><strong>{card.name}</strong><p>{card.text}</p></div>
                <button aria-label={'移除 ' + card.name + ' 的书签'} onClick={() => ui.bookmark(card)}>
                  <Mark kind="bookmark" fill />
                </button>
              </div>
            })}
          </div>}
          <button className="x-cancel" onClick={cancel}>
            {panel === 'views' ? '知道了' : panel === 'saved' ? '完成' : '取消'}
          </button>
        </div>
      )}
    </div>
  )
}

function ShareOptions({ post, close }: { post: PostCard; close: (message?: string) => void }) {
  const [manual, setManual] = useState(false)
  const url = post.id !== 'profile' && /^https?:$/.test(location.protocol)
    ? postLink(location.href, post.id) : null
  const content = url ?? post.text
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(content)
      close(url ? '链接已复制' : '帖子内容已复制')
    } catch { setManual(true) }
  }
  const share = async () => {
    try {
      await navigator.share(url ? { title: 'X 帖子预览', url } : { text: content })
      close()
    } catch (error) {
      if ((error as Error).name !== 'AbortError') setManual(true)
    }
  }
  return <>
    <button className="x-option" onClick={copy}>{url ? <Link2 /> : <Copy />}{url ? '复制帖子链接' : '复制帖子内容'}</button>
    {typeof navigator.share === 'function' && <button className="x-option" onClick={share}><Share />分享帖子…</button>}
    {manual && <label className="x-copy">长按下方内容复制
      <input readOnly value={content} onFocus={e => e.currentTarget.select()} />
    </label>}
  </>
}

function Composer({ post, kind, profile, ui }: {
  post: PostCard; kind: 'reply' | 'quote'; profile?: Profile; ui: PostControls
}) {
  const [draft, setDraft] = useState('')
  const remaining = textLimit - Array.from(draft).length
  const canSend = draft.trim() !== '' && remaining >= 0
  const reply = kind === 'reply'
  const past = reactionFor(ui.state, post.id)[reply ? 'replies' : 'quotes']
  return (
    <form className="x-composer" onSubmit={event => {
      event.preventDefault()
      if (!canSend) return
      ui.update({ kind, id: post.id, text: draft })
      ui.close(reply ? '已回复，仅本次预览可见' : '已引用，仅本次预览可见')
    }}>
      <div className="x-compose-top">
        <button type="button" onClick={() => ui.close()}>取消</button>
        <button type="submit" disabled={!canSend}>{reply ? '回复' : '发帖'}</button>
      </div>
      <div className="x-compose-scroll">
        {reply && <div className="x-original">
          {post.face}
          <div><strong>{post.name}</strong> <span>{post.handle}</span><p>{post.text}</p>
            <span>回复 <b>{post.handle}</b></span></div>
        </div>}
        <div className="x-write">
          {profile && <AccountAvatar site="x" profile={profile} />}
          <div>
            <textarea aria-label={reply ? '发布你的回复' : '添加评论'} rows={3} value={draft}
              placeholder={reply ? '发布你的回复' : '添加评论'} onChange={e => setDraft(e.target.value)} />
            {!reply && <div className="x-quoted"><strong>{post.name}</strong> <span>{post.handle}</span><p>{post.text}</p></div>}
          </div>
        </div>
        {past.length > 0 && <div className="x-past">
          <strong>{reply ? '我的回复' : '我的引用'}</strong>
          {past.map((text, i) => <p key={i}>{text}</p>)}
        </div>}
      </div>
      <div className="x-compose-foot">仅本次预览可见
        <span className={remaining < 0 ? 'x-over' : undefined}>{remaining}</span>
      </div>
    </form>
  )
}
