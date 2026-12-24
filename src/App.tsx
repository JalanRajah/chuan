import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import {
  names,
  platforms,
  type Bookmark,
  type Platform,
  type Post,
  type Snapshot,
  type Source,
} from './data/model'
import {
  android,
  changeSession,
  init,
  openLink,
  readNotices,
  readSource,
  reviewSession,
  saveLibrary,
  takeShare,
} from './data/runtime'
import { useFeeds } from './data/useFeeds'
import Feed, { Article } from './screens/Feed'
import { Library, Editor } from './screens/Library'
import { SourceList, Configure } from './screens/Sources'
import { Header, PlatformBar, type MenuHandle, type Page } from './screens/Navigation'
import { Icon, Logo, Row, Sheet, type Filter } from './ui'

type Modal =
  | { type: 'editor'; initial?: string; record?: Bookmark }
  | { type: 'detail'; post: Post }
  | { type: 'config'; platform: Platform }
  | { type: 'options' | 'privacy' | 'clear' | 'about' }

export default function App() {
  const [initial, setInitial] = useState<Snapshot>()
  const [error, setError] = useState('')
  useEffect(() => {
    void init().then(setInitial, (e) => setError(e.message))
  }, [])
  if (!initial)
    return (
      <div className="pending" role="status">
        <Logo />
        {error || '正在打开 Chuan…'}
      </div>
    )
  return <Chuan initial={initial} />
}

function Chuan({ initial }: { initial: Snapshot }) {
  const [data, setData] = useState(initial)
  const [tab, setTab] = useState<Page>('home')
  const menu = useRef<MenuHandle>(null)
  const [filter, setFilter] = useState<Filter>('all')
  const [savedFilter, setSavedFilter] = useState<Filter>('all')
  const positions = useRef<Record<string, number>>({})
  const view = tab === 'home' ? 'home-' + filter : tab === 'saved' ? 'saved-' + savedFilter : tab
  useLayoutEffect(() => {
    window.scrollTo(0, positions.current[view] ?? 0)
  }, [view])
  const [modal, setModal] = useState<Modal>()
  const [notices, setNotices] = useState('')
  const [toast, setToast] = useState<{ text: string; scope?: 'feed' }>()
  const [refreshing, setRefreshing] = useState(false)
  const refreshId = useRef(0)
  useLayoutEffect(() => {
    // The read may finish in the background after a platform or timeline change.
    refreshId.current++
    setRefreshing(false)
    setToast((current) => (current?.scope === 'feed' ? undefined : current))
  }, [view, data.xForYou])
  const [testing, setTesting] = useState(false)
  const timer = useRef<number>(0)
  const feed = useFeeds(data, tab === 'home' && !modal && !testing)
  const { samples, sources, sessions, saved, demo, textOnly } = data
  const count = platforms.filter((id) => sources[id] || sessions?.[id]).length
  const keys = new Set(saved.map((s) => s.key))

  function notify(text: string, scope?: 'feed') {
    clearTimeout(timer.current)
    setToast({ text, scope })
    timer.current = window.setTimeout(() => setToast(undefined), 2300)
  }
  function close() {
    setModal(undefined)
  }
  function go(next: Page) {
    positions.current[view] = window.scrollY
    menu.current?.dismiss()
    close()
    setTab(next)
  }
  function changeFilter(next: Filter) {
    positions.current[view] = window.scrollY
    if (tab === 'saved') setSavedFilter(next)
    else setFilter(next)
  }
  async function refreshCurrent() {
    positions.current[view] = 0
    window.scrollTo(0, 0)
    if (refreshing) return
    if (demo) return notify('当前为示例模式', 'feed')
    if (filter === 'all' ? !count : !sources[filter] && !sessions?.[filter]) {
      return notify(filter === 'all' ? '请先连接来源' : '请先连接 ' + names[filter], 'feed')
    }
    const id = ++refreshId.current
    setToast(undefined)
    setRefreshing(true)
    try {
      const added = await feed.refresh(filter)
      if (id === refreshId.current && added !== undefined) {
        notify(added ? '新增 ' + added + ' 条动态' : '已刷新', 'feed')
      }
    } finally {
      if (id === refreshId.current) setRefreshing(false)
    }
  }
  function showConnected(platform: Platform) {
    // A newly connected source must be visible even if the other platform was selected.
    if (filter !== 'all' && filter !== platform) setFilter('all')
    positions.current['home-all'] = 0
    positions.current['home-' + platform] = 0
    go('home')
  }
  function run(promise: Promise<unknown>) {
    void promise.catch((e) => {
      close()
      notify(e.message)
    })
  }
  function add() {
    setModal({ type: 'editor' })
  }
  function edit(record: Bookmark) {
    setModal({ type: 'editor', record })
  }
  function detail(post: Post) {
    setModal({ type: 'detail', post })
  }
  function open(key: string) {
    const sample = feed.sampleMap.get(key)
    if (sample) detail(sample)
    else run(openLink(key))
  }
  useEffect(() => {
    window.chuanBack = () => {
      if (document.querySelector('.post-video.expanded')) {
        window.dispatchEvent(new Event('chuan-exit-player'))
        return true
      }
      if (testing) return true
      if (menu.current?.dismiss()) return true
      if (modal) close()
      else if (tab !== 'home') go('home')
      else return false
      return true
    }
    return () => {
      delete window.chuanBack
    }
  }, [tab, view, modal, testing])
  useEffect(() => {
    function shared() {
      run(
        takeShare().then((value) => {
          if (value) {
            menu.current?.dismiss()
            setModal({ type: 'editor', initial: value })
          }
        }),
      )
    }
    window.addEventListener('chuan-share', shared)
    shared()
    return () => window.removeEventListener('chuan-share', shared)
  }, [])

  async function update(changes: Partial<Snapshot>, op: Parameters<typeof saveLibrary>[1], args = {}) {
    await saveLibrary({ ...data, ...changes }, op, args)
    setData((previous) => ({ ...previous, ...changes }))
  }
  async function put(record: Bookmark, imported = false) {
    const rest = saved.filter((s) => s.key !== record.key)
    await update({ saved: [record, ...rest] }, 'put', { record })
    if (imported) {
      setSavedFilter('all')
      go('saved')
      positions.current['saved-all'] = 0
      window.scrollTo(0, 0)
    } else close()
    notify(keys.has(record.key) ? '已更新收藏' : '已保存到本机收藏')
  }
  function mark({ key }: Post) {
    const found = saved.find((record) => record.key === key)
    if (found) edit(found)
    else run(put({ key, tags: '', title: '', note: '', savedAt: Date.now() }))
  }
  async function remove(key?: string) {
    const items = key ? saved.filter((s) => s.key !== key) : []
    await update({ saved: items }, key ? 'remove' : 'clearBookmarks', { key })
    close()
    notify(key ? '已删除收藏' : '收藏已清空')
  }
  async function connect(platform: Platform, source: Source) {
    setTesting(true)
    try {
      const posts = await readSource(platform, source, true)
      feed.validated.current = { platform, source, posts }
      await update({ sources: { ...sources, [platform]: source }, demo: false }, 'connect', {
        platform,
        source,
      })
      showConnected(platform)
      notify('已保存接口，读取到 ' + posts.length + ' 条动态')
    } finally {
      setTesting(false)
    }
  }
  async function review(platform: Platform, prompt?: string, resume?: () => void) {
    setTesting(true)
    try {
      const timeline = feed.timelines[platform]
      const page = prompt ?? timeline?.prompt ?? timeline?.morePrompt
      if (await reviewSession(platform, page)) {
        if (resume) {
          resume()
          return
        }
        go('home')
        if (page && page === timeline?.morePrompt) timeline.loadMore()
        else void timeline?.refresh()
      }
    } finally {
      setTesting(false)
    }
  }
  async function session(platform: Platform, login: boolean) {
    setTesting(true)
    try {
      if (!(await changeSession(platform, login))) return
      const next = { ...sessions }
      if (login) next[platform] = true
      else delete next[platform]
      setData((previous) => ({ ...previous, sessions: next, demo: login ? false : previous.demo }))
      if (login) showConnected(platform)
      else {
        if (filter === platform && !sources[platform]) setFilter('all')
        close()
      }
      notify(names[platform] + (login ? ' 已登录' : ' 已退出本机登录'))
    } finally {
      setTesting(false)
    }
  }
  async function forget(platform: Platform) {
    const remaining = { ...sources }
    delete remaining[platform]
    await update({ sources: remaining }, 'forget', { platform })
    if (filter === platform && !sessions?.[platform]) setFilter('all')
    close()
    notify('已移除接口')
  }
  function toggle(key: 'demo' | 'textOnly') {
    const enabled = !data[key]
    run(update({ [key]: enabled }, 'prefs', { key, enabled }))
  }
  const display = (
    <Row
      icon="image"
      title="纯文字阅读"
      detail="隐藏动态中的配图和视频"
      checked={textOnly}
      onClick={() => toggle('textOnly')}
    />
  )
  const mode = samples && <Row icon="code" title="示例模式" checked={demo} onClick={() => toggle('demo')} />
  const xForYou = !demo && sessions?.x ? (data.xForYou ?? true) : undefined
  return (
    <main>
      <Header
        page={tab}
        go={go}
        menuRef={menu}
        demo={demo}
        xForYou={filter === 'ig' ? undefined : xForYou}
        selectX={(enabled) => {
          window.scrollTo(0, 0)
          positions.current['home-all'] = positions.current['home-x'] = 0
          run(update({ xForYou: enabled }, 'prefs', { key: 'xForYou', enabled }))
        }}
        refresh={!demo && count ? () => run(feed.refresh()) : undefined}
        busy={feed.busy('all')}
        add={add}
        options={() => setModal({ type: 'options' })}
      />
      {tab === 'home' && (
        <PlatformBar value={filter} change={changeFilter} refresh={() => run(refreshCurrent())}>
          <Feed
            {...feed}
            busy={feed.busy(filter)}
            filter={filter}
            demo={demo}
            textOnly={textOnly}
            saved={keys}
            connected={!!count}
            xForYou={xForYou}
            review={(platform, prompt, resume) => run(review(platform, prompt, resume))}
            configure={() => go('sources')}
            detail={detail}
            toggle={mark}
          />
        </PlatformBar>
      )}
      {tab === 'sources' && (
        <SourceList
          data={data}
          issues={feed.issues}
          switchDemo={() => toggle('demo')}
          configure={(platform) => setModal({ type: 'config', platform })}
        />
      )}
      {tab === 'saved' && (
        <PlatformBar value={savedFilter} change={changeFilter}>
          <Library filter={savedFilter} saved={saved} samples={feed.sampleMap} edit={edit} add={add} />
        </PlatformBar>
      )}
      {tab === 'profile' && (
        <div className="inset">
          <div className="profile">
            <span className="tile">
              <Logo />
            </span>
            <div>
              <h2>本机资料</h2>
              <p>
                {saved.length} 条收藏 · {count} 个已配置来源
              </p>
            </div>
          </div>
          <h2 className="group-label">阅读</h2>
          <div className="group">
            {display}
            {mode}
            <Row icon="sources" title="管理来源" onClick={() => go('sources')} />
          </div>
          <h2 className="group-label">本地数据</h2>
          <div className="group">
            <Row icon="link" title="导入链接" onClick={add} />
            <Row icon="privacy" title="隐私与存储" onClick={() => setModal({ type: 'privacy' })} />
            {saved.length > 0 && (
              <Row icon="delete" title="清空收藏" danger onClick={() => setModal({ type: 'clear' })} />
            )}
          </div>
          <div className="group">
            <Row icon="info" title="关于 Chuan" onClick={() => setModal({ type: 'about' })} />
          </div>
        </div>
      )}

      {modal?.type === 'config' && (
        <Configure
          platform={modal.platform}
          sources={sources}
          samples={samples}
          busy={testing}
          signedIn={!!sessions?.[modal.platform]}
          debugDevice={data.debugDevice}
          issue={feed.issues[modal.platform]}
          review={demo ? undefined : () => run(review(modal.platform))}
          session={(login) => session(modal.platform, login)}
          close={close}
          connect={(source) => connect(modal.platform, source)}
          forget={() => run(forget(modal.platform))}
        />
      )}
      {modal?.type === 'editor' && (
        <Editor
          key={modal.record?.key ?? modal.initial}
          record={modal.record}
          initial={modal.initial}
          saved={saved}
          close={close}
          sample={feed.sampleMap.get(modal.record?.key ?? '')}
          save={(record) => run(put(record, !modal.record))}
          remove={(key) => run(remove(key))}
          open={open}
        />
      )}
      {modal?.type === 'detail' && (
        <Sheet title={modal.post.sample ? '示例动态' : '动态详情'} close={close}>
          <Article
            post={modal.post}
            textOnly={textOnly}
            toggle={() => mark(modal.post)}
            marked={keys.has(modal.post.key)}
            detail={close}
            expand
          />
          {!modal.post.sample && (
            <button className="primary" onClick={() => open(modal.post.key)}>
              打开原文 <Icon name="open" size={18} />
            </button>
          )}
        </Sheet>
      )}
      {modal?.type === 'options' && (
        <Sheet title="显示设置" close={close}>
          {display}
          {mode}
          <Row icon="sources" title="管理来源" onClick={() => go('sources')} />
        </Sheet>
      )}
      {modal?.type === 'clear' && (
        <Sheet title="清空全部收藏？" close={close}>
          <p className="explain">将永久删除本机的 {saved.length} 条收藏和备注。接口配置会保留。</p>
          <button className="primary destructive" onClick={() => run(remove())}>
            确认清空
          </button>
          <button className="secondary" onClick={close}>
            取消
          </button>
        </Sheet>
      )}
      {modal?.type === 'privacy' && (
        <Sheet title="隐私与存储" close={close}>
          <p className="explain">
            收藏保存在本机，仅记录链接或示例编号，以及你填写的标题、标签和备注。卸载应用将删除这些数据。
          </p>
          <p className="explain">
            导入链接不会自动打开网页。自定义接口只接收无登录凭证的读取请求。动态正文不会写入收藏。
          </p>
          {android && (
            <p className="explain">
              两个平台的登录会话和网页数据分别由本机 WebView
              保存。登录后，应用在前台读取所选动态、图片和视频。 Chuan
              不读取密码，也不会把会话交给自定义接口。可在来源中分别退出本机登录。
            </p>
          )}
        </Sheet>
      )}
      {modal?.type === 'about' && (
        <Sheet title="关于 Chuan" close={close}>
          <h3 className="brand">
            <Logo />
            Chuan
          </h3>
          <p className="explain">
            Android · 0.1.0-alpha.1
            <br />
            用于浏览 Instagram 和 X 的结构化内容，管理本机收藏。
          </p>
          <p className="explain">
            底栏与菜单采用 Liquid Glass 的 GlassTabBar 和 GlassMenu，图标来自
            Hugeicons。组件许可随安装包附带。
            {samples && '示例图片来自 Unsplash，作者资料为虚构。'}
          </p>
          <details
            onToggle={(event) => {
              if (event.currentTarget.open && !notices) {
                void readNotices().then(setNotices, () => setNotices('许可文件读取失败'))
              }
            }}
          >
            <summary>前端组件许可</summary>
            <pre>{notices || '正在读取…'}</pre>
          </details>
        </Sheet>
      )}
      {(toast || refreshing) && (
        <div className="toast" role="status">
          {toast?.text ?? '正在刷新…'}
        </div>
      )}
    </main>
  )
}
