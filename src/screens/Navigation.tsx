import { useImperativeHandle, useState, type ReactNode, type Ref } from 'react'
import {
  GlassMenu,
  GlassMenuContent,
  GlassMenuItem,
  GlassMenuSeparator,
  GlassMenuTrigger,
} from '../components/liquid-glass/glass-menu'
import { GlassTabBar, GlassTabBarPanel } from '../components/liquid-glass/glass-tab-bar'
import { names } from '../data/model'
import { Circle, Icon, Logo, Network, type Filter } from '../ui'

const filters = [
  { value: 'all', label: '全部', icon: <Logo /> },
  { value: 'ig', label: names.ig, icon: <Network platform="ig" /> },
  { value: 'x', label: names.x, icon: <Network platform="x" /> },
] as const

export function PlatformBar({
  value,
  change,
  refresh,
  children,
}: {
  value: Filter
  change: (filter: Filter) => void
  refresh?: () => void
  children: ReactNode
}) {
  return (
    <GlassTabBar
      items={filters}
      value={value}
      onValueChange={change}
      onReselect={refresh}
      reselectDescription="再点一次，返回顶部并刷新动态"
      aria-label="平台切换"
      className="bottom-tabs"
    >
      {filters.map((item) => (
        <GlassTabBarPanel key={item.value} value={item.value} className="section-panel" keepMounted={false}>
          {value === item.value && children}
        </GlassTabBarPanel>
      ))}
    </GlassTabBar>
  )
}

const pages = { home: '首页', sources: '来源', saved: '收藏', profile: '我的' }
export type Page = keyof typeof pages
export type MenuHandle = { dismiss: () => boolean }

type HeaderProps = {
  page: Page
  go: (page: Page) => void
  menuRef: Ref<MenuHandle>
  demo: boolean
  xForYou?: boolean
  selectX: (enabled: boolean) => void
  refresh?: () => void
  busy: boolean
  add: () => void
  options: () => void
}

export function Header({
  page,
  go,
  menuRef,
  demo,
  xForYou,
  selectX,
  refresh,
  busy,
  add,
  options,
}: HeaderProps) {
  // Keep popup animation and focus changes local. Android Back only needs to dismiss it.
  const [menuOpen, setMenuOpen] = useState(false)
  useImperativeHandle(
    menuRef,
    () => ({
      dismiss() {
        if (menuOpen) setMenuOpen(false)
        return menuOpen
      },
    }),
    [menuOpen],
  )

  return (
    <header className="page-title">
      {page === 'home' ? (
        <>
          <h1 className="brand">
            <Logo />
            Chuan
          </h1>
          {demo && (
            <button className="demo" onClick={() => go('sources')}>
              示例
            </button>
          )}
        </>
      ) : (
        <>
          <Circle icon="back" label="返回首页" onClick={() => go('home')} />
          <h1>{pages[page]}</h1>
        </>
      )}
      <div className="grow" />
      {page === 'home' && xForYou !== undefined && (
        <div className="timeline-choice" role="group" aria-label="X 动态">
          {[true, false].map((recommended) => (
            <button
              key={String(recommended)}
              aria-label={recommended ? '为你推荐' : '正在关注'}
              aria-pressed={xForYou === recommended}
              onClick={() => {
                if (recommended !== xForYou) selectX(recommended)
              }}
            >
              <span>{recommended ? '为你' : '正在'}</span>
              {recommended ? '推荐' : '关注'}
            </button>
          ))}
        </div>
      )}
      <GlassMenu tempo="quick" open={menuOpen} onOpenChange={setMenuOpen}>
        <GlassMenuTrigger
          aria-label="功能菜单"
          data-glass-static-backdrop=""
          className="app-menu-trigger w-12 px-0"
        >
          <Icon name="more" />
        </GlassMenuTrigger>
        <GlassMenuContent side="bottom" align="end" className="app-menu">
          {(Object.keys(pages) as Page[]).map(
            (target) =>
              target !== page && (
                <GlassMenuItem key={target} onSelect={() => go(target)}>
                  <Icon name={target} />
                  {pages[target]}
                </GlassMenuItem>
              ),
          )}
          <GlassMenuSeparator />
          {page === 'home' && refresh && (
            <GlassMenuItem disabled={busy} onSelect={refresh}>
              <Icon name="refresh" />
              刷新动态
            </GlassMenuItem>
          )}
          <GlassMenuItem onSelect={add}>
            <Icon name="link" />
            导入链接
          </GlassMenuItem>
          <GlassMenuItem onSelect={options}>
            <Icon name="filter" />
            显示设置
          </GlassMenuItem>
        </GlassMenuContent>
      </GlassMenu>
    </header>
  )
}
