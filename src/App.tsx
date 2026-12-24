import { useEffect, useRef, useState } from 'react'
import { GlassTabBar, GlassTabBarPanel } from './components/liquid-glass/glass-tab-bar'
import { type Bookmark, type Platform, type Post, type Snapshot, type Source } from './data/model'
import { init, openLink, readNotices, readSource, saveLibrary, takeShare } from './data/runtime'
import { useFeeds } from './data/useFeeds'
import Feed, { Article } from './screens/Feed'
import { Library, Editor } from './screens/Library'
import { SourceList, Configure } from './screens/Sources'
import { Icon, Logo, Row, Sheet } from './ui'

const sections = [
  { value: 'home', label: '首页', icon: <Icon name="home" /> },
  { value: 'sources', label: '来源', icon: <Icon name="sources" /> },
  { value: 'saved', label: '收藏', icon: <Icon name="saved" /> },
  { value: 'profile', label: '我的', icon: <Icon name="profile" /> },
] as const
type Tab = (typeof sections)[number]['value']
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
  const [tab, setTab] = useState<Tab>('home')
  const [modal, setModal] = useState<Modal>()
  const [notices, setNotices] = useState('')
  const [toast, setToast] = useState('')
  const [testing, setTesting] = useState(false)
  const timer = useRef<number>(0)
  const feed = useFeeds(data)
  const { samples, sources, saved, demo, textOnly } = data
  const count = Object.keys(sources).length
  const keys = new Set(saved.map((s) => s.key))

  function notify(message: string) {
    clearTimeout(timer.current)
    setToast(message)
    timer.current = window.setTimeout(() => setToast(''), 2300)
  }
  function close() {
    setModal(undefined)
  }
  function go(next: Tab) {
    close()
    setTab(next)
    window.scrollTo(0, 0)
  }
  function run(promise: Promise<void>) {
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
      if (testing) return true
      if (modal) close()
      else if (tab !== 'home') go('home')
      else return false
      return true
    }
    return () => {
      delete window.chuanBack
    }
  }, [tab, modal, testing])
  useEffect(() => {
    function shared() {
      run(
        takeShare().then((value) => {
          if (value) setModal({ type: 'editor', initial: value })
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
    if (imported) go('saved')
    else close()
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
      go('home')
      notify('已保存接口，读取到 ' + posts.length + ' 条动态')
    } finally {
      setTesting(false)
    }
  }
  async function forget(platform: Platform) {
    const remaining = { ...sources }
    delete remaining[platform]
    await update({ sources: remaining }, 'forget', { platform })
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
      detail="隐藏动态中的配图"
      checked={textOnly}
      onClick={() => toggle('textOnly')}
    />
  )
  const mode = samples && <Row icon="code" title="示例模式" checked={demo} onClick={() => toggle('demo')} />
  return (
    <main>
      <GlassTabBar
        value={tab}
        onValueChange={go}
        items={sections}
        aria-label="主导航"
        className="bottom-tabs"
      >
        <GlassTabBarPanel value="home" className="section-panel">
          <Feed
            {...feed}
            demo={demo}
            textOnly={textOnly}
            saved={keys}
            connected={!!count}
            configure={() => go('sources')}
            add={add}
            detail={detail}
            toggle={mark}
            options={() => setModal({ type: 'options' })}
          />
        </GlassTabBarPanel>
        <GlassTabBarPanel value="sources" className="section-panel">
          <SourceList
            data={data}
            switchDemo={() => toggle('demo')}
            configure={(platform) => setModal({ type: 'config', platform })}
          />
        </GlassTabBarPanel>
        <GlassTabBarPanel value="saved" className="section-panel">
          <Library saved={saved} samples={feed.sampleMap} edit={edit} add={add} />
        </GlassTabBarPanel>
        <GlassTabBarPanel value="profile" className="section-panel">
          <header className="page-title">
            <h1>我的</h1>
          </header>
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
        </GlassTabBarPanel>
      </GlassTabBar>

      {modal?.type === 'config' && (
        <Configure
          platform={modal.platform}
          sources={sources}
          samples={samples}
          busy={testing}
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
            导入链接不会自动打开网页。只有验证或读取已配置的接口时才会请求数据。动态正文仅用于本次显示，应用不读取社交账号的密码或
            Cookie。
          </p>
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
            底栏采用 Liquid Glass 的 GlassTabBar，图标来自 Hugeicons。组件许可随安装包附带。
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
      {toast && (
        <div className="toast" role="status">
          {toast}
        </div>
      )}
    </main>
  )
}
