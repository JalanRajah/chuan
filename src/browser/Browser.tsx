import { useEffect, useState } from 'react'
import {
  GlassMenu,
  GlassMenuContent,
  GlassMenuItem,
  GlassMenuSeparator,
  GlassMenuTrigger,
} from '../components/liquid-glass/glass-menu'
import { GlassTabBar, GlassTabBarPanel } from '../components/liquid-glass/glass-tab-bar'
import { names, platforms, type Bookmark, type Library as Data, type Platform } from '../data/model'
import { postLink } from '../data/links'
import { android, browserCommand, init, readNotices, saveLibrary, takeShare } from '../data/runtime'
import { Editor, Library } from '../screens/Library'
import { Icon, Network, Sheet } from '../ui'
import { domains, links, useBrowser } from './useBrowser'

// One ordered list drives both cold start and tab order. There is no aggregate route.
const items = platforms.map((value) => ({ value, label: names[value], icon: <Network platform={value} /> }))

type Dialog =
  | { kind: 'saved' }
  | { kind: 'editor'; record?: Bookmark; initial?: string; fromLibrary?: boolean }
  | { kind: 'reset'; platform: Platform }
  | { kind: 'about' }
  | { kind: 'notices'; content: string }

export default function Browser() {
  const [library, setLibrary] = useState<Data>()
  const [menu, setMenu] = useState(false)
  const [dialog, setDialog] = useState<Dialog>()
  const [message, setMessage] = useState('')
  const { tab, page, select, open, command, failure, setViewport } = useBrowser(menu || !!dialog)
  const dismiss = () => setDialog(undefined)
  const showLibrary = () => setDialog({ kind: 'saved' })
  function close() {
    if (dialog?.kind === 'editor' && dialog.fromLibrary) showLibrary()
    else if (dialog?.kind === 'notices') setDialog({ kind: 'about' })
    else dismiss()
  }
  const add = () => setDialog({ kind: 'editor', fromLibrary: true })
  const edit = (record: Bookmark) => setDialog({ kind: 'editor', record, fromLibrary: true })

  useEffect(() => {
    // The first website can load while Room opens.
    init()
      .then(setLibrary)
      .catch((error) => setMessage(error.message))
  }, [])
  useEffect(() => {
    if (!library || !android) return
    async function receive() {
      const shared = await takeShare()
      if (!shared) return
      setMenu(false)
      setDialog({ kind: 'editor', initial: postLink(shared) || '' })
    }
    const take = () => receive().catch((error) => setMessage(error.message))
    window.addEventListener('chuan-share', take)
    take()
    return () => window.removeEventListener('chuan-share', take)
  }, [!!library])
  useEffect(() => {
    // The native host has already checked full screen video and the active site's history.
    window.chuanBack = () => {
      if (dialog) close()
      else if (menu) setMenu(false)
      else return false
      return true
    }
    return () => {
      delete window.chuanBack
    }
  }, [dialog, menu])
  useEffect(() => {
    if (!message) return
    const timer = setTimeout(() => setMessage(''), 2200)
    return () => clearTimeout(timer)
  }, [message])

  const saved = library?.saved ?? []
  const current = saved.find((record) => record.key === page?.post)
  async function update(key: string, record?: Bookmark) {
    if (!library) return
    const other = saved.filter((item) => item.key !== key)
    const next = { ...library, saved: record ? [record, ...other] : other }
    try {
      if (record) await saveLibrary(next, 'put', { record })
      else await saveLibrary(next, 'remove', { key })
      setLibrary(next)
      close()
      if (dialog?.kind !== 'editor' || !dialog.fromLibrary) setMessage(record ? '已保存到本机' : '已删除收藏')
    } catch (error) {
      setMessage((error as Error).message)
    }
  }
  async function reset(platform: Platform) {
    try {
      await browserCommand({ action: 'reset', platform })
      select(platform)
      setMessage('已重置 ' + names[platform] + ' 登录状态')
    } catch (error) {
      setMessage((error as Error).message)
    } finally {
      dismiss()
    }
  }
  return (
    <main className="browser-ui">
      <GlassTabBar
        items={items}
        value={tab}
        onValueChange={(value) => {
          if (value !== tab) select(value)
        }}
        onReselect={android ? () => command('home') : undefined}
        reselectDescription="返回当前网站首页"
        aria-label="平台切换"
        className="bottom-tabs"
      >
        {items.map((item) => (
          <GlassTabBarPanel key={item.value} value={item.value} keepMounted={false} className="section-panel">
            {tab === item.value && (
              <section ref={setViewport} className="site-frame" aria-label={names[tab] + ' 网页'}>
                {!android && (
                  <div className="site-message">
                    <Network platform={tab} />
                    <p>Android 版会在这里直接加载 {names[tab]} 手机网页版。</p>
                    <a
                      className="primary compact"
                      href={links[tab]}
                      target="_blank"
                      rel="noopener noreferrer"
                    >
                      在浏览器中打开 {names[tab]} <Icon name="open" size={18} />
                    </a>
                  </div>
                )}
                {failure && (
                  <div className="site-message" role="alert">
                    <p>{failure}</p>
                    <button className="primary compact" onClick={() => select(tab)}>
                      重试
                    </button>
                  </div>
                )}
              </section>
            )}
          </GlassTabBarPanel>
        ))}
      </GlassTabBar>
      <div className="site-controls">
        {page && page.progress < 100 && !page.error && (
          <div className="load-line" style={{ width: page.progress + '%' }} />
        )}
        <GlassMenu tempo="quick" open={menu} onOpenChange={setMenu}>
          <GlassMenuTrigger
            aria-label="功能菜单"
            data-glass-static-backdrop=""
            className="app-menu-trigger w-12 px-0"
          >
            <Icon name="more" />
          </GlassMenuTrigger>
          <GlassMenuContent side="top" align="end" sideOffset={14} className="app-menu site-menu">
            <div className="current-site" dir="ltr">
              {page?.host || domains[tab]}
            </div>
            {android && (
              <>
                <GlassMenuItem disabled={!page?.canBack} onSelect={() => command('back')}>
                  <Icon name="back" />
                  后退
                </GlassMenuItem>
                <GlassMenuItem disabled={!page?.canForward} onSelect={() => command('forward')}>
                  <Icon name="next" />
                  前进
                </GlassMenuItem>
                <GlassMenuItem onSelect={() => command('reload')}>
                  <Icon name="refresh" />
                  刷新网页
                </GlassMenuItem>
                <GlassMenuSeparator />
                <GlassMenuItem
                  disabled={!page?.post || !library}
                  onSelect={() => setDialog({ kind: 'editor', record: current, initial: page?.post })}
                >
                  <Icon name="saved" filled={!!current} />
                  {current ? '编辑当前收藏' : '收藏当前帖子'}
                </GlassMenuItem>
              </>
            )}
            <GlassMenuItem onSelect={showLibrary} disabled={!library}>
              <Icon name="sources" />
              本机收藏
            </GlassMenuItem>
            <GlassMenuSeparator />
            {android && (
              <GlassMenuItem onSelect={() => setDialog({ kind: 'reset', platform: tab })}>
                <Icon name="privacy" />
                重置本站登录
              </GlassMenuItem>
            )}
            <GlassMenuItem onSelect={() => setDialog({ kind: 'about' })}>
              <Icon name="info" />
              关于 Chuan
            </GlassMenuItem>
          </GlassMenuContent>
        </GlassMenu>
      </div>
      {page?.error && (
        <button className="site-retry" aria-label={page.error + '，重试'} onClick={() => command('reload')}>
          <Icon name="refresh" />
        </button>
      )}
      {dialog?.kind === 'saved' && (
        <Sheet title="本机收藏" close={close}>
          <button className="add-bookmark" onClick={add}>
            <Icon name="link" size={19} />
            导入链接
          </button>
          {saved.length ? (
            <Library filter="all" saved={saved} samples={new Map()} add={add} edit={edit} />
          ) : (
            <p className="explain">还没有收藏。打开单条帖子后，在底栏菜单中选择「收藏当前帖子」。</p>
          )}
        </Sheet>
      )}
      {dialog?.kind === 'editor' && (
        <Editor
          key={dialog.record?.key ?? dialog.initial ?? ''}
          record={dialog.record}
          initial={dialog.initial}
          saved={saved}
          close={close}
          remove={(key) => update(key)}
          save={(record) => update(record.key, record)}
          open={(key) => {
            dismiss()
            open(key)
          }}
        />
      )}
      {dialog?.kind === 'reset' && (
        <Sheet title={'重置 ' + names[dialog.platform] + ' 登录？'} close={close}>
          <p className="explain">
            清除本站在 Chuan Browser 中的登录状态和本地网站数据。你的收藏和其他应用的登录状态会保留。
          </p>
          <button className="primary destructive" onClick={() => reset(dialog.platform)}>
            确认重置
          </button>
          <button className="secondary" onClick={close}>
            取消
          </button>
        </Sheet>
      )}
      {dialog?.kind === 'about' && (
        <Sheet title="关于 Chuan" close={close}>
          <p className="explain">
            Chuan Browser 在 Android 上直接打开 Instagram 和 X
            的手机网页版。登录和互动由网站处理，两个网站使用独立的浏览会话。
          </p>
          <p className="explain">收藏链接、标签和备注只保存在本机。打开收藏时，网站会收到访问请求。</p>
          <button
            className="secondary"
            onClick={() =>
              readNotices()
                .then((content) => setDialog({ kind: 'notices', content }))
                .catch((error) => setMessage(error.message))
            }
          >
            开源许可
          </button>
        </Sheet>
      )}
      {dialog?.kind === 'notices' && (
        <Sheet title="开源许可" close={close}>
          <pre className="license">{dialog.content}</pre>
        </Sheet>
      )}
      {message && !dialog && !menu && (
        <div className="site-status" role="status">
          {message}
        </div>
      )}
    </main>
  )
}
