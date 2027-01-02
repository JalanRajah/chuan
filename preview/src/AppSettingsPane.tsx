import { type Ref, useState } from 'react'
import { ChevronLeft, ChevronRight, ChevronsUpDown, House, Layers, X } from 'lucide-react'
import { StartPagePicker, type StartPageOption } from './StartPagePicker'
import type { SelectAccount, AccountBook, Platform } from './previewAccounts'
import { PlatformManagementPage } from './PlatformManagementPage'

type Props = {
  layerRef: Ref<HTMLDivElement>
  open: boolean
  platformsOpen: boolean
  startLink: Ref<HTMLButtonElement>
  pickingStart: boolean
  startPage: Platform
  current: StartPageOption
  platforms: readonly StartPageOption[]
  accounts: AccountBook
  onAccount: SelectAccount
  dockOrder: readonly string[]
  onDockChange: (order: string[]) => void
  onStart: () => void
  onChoose: (platform: Platform) => boolean
  onBack: () => void
  onDismiss: () => void
  navRef: Ref<HTMLButtonElement>
  platformsRef: Ref<HTMLButtonElement>
  onPlatforms: () => void
}

export function AppSettingsPane({
  layerRef, open, platformsOpen: requestedPage, startLink, pickingStart, startPage, current, platforms, onStart, onChoose,
  onBack, onDismiss, navRef, platformsRef, onPlatforms, accounts, onAccount, dockOrder, onDockChange,
}: Props) {
  // Keep the outgoing page visible throughout the slide down, including a
  // dismissal from the nested page. Reopening always starts on Settings.
  const [platformsOpen, setPlatformsOpen] = useState(requestedPage)
  if (open && platformsOpen !== requestedPage) setPlatformsOpen(requestedPage)
  return (
    <div ref={layerRef} className="settings-layer" data-glass-skip="" inert={!open}
      role={open ? 'dialog' : undefined} aria-modal={open || undefined}
      aria-label={open ? (pickingStart ? '设置起始页' : platformsOpen ? '平台管理' : 'Chuan 设置') : undefined}>
      <button type="button" className="settings-scrim" tabIndex={-1} aria-hidden="true" onClick={pickingStart ? onBack : onDismiss} />
      <div className="settings-sheet" id="settings-sheet">
        <div inert={pickingStart} className={'settings-controls' + (platformsOpen ? ' platform-management' : '')}>
          <header>
            <button type="button" ref={navRef} className="settings-nav"
              aria-label={platformsOpen ? '返回 Chuan 设置' : '关闭设置'}
              onClick={platformsOpen ? onBack : onDismiss}>
              <span>
                {platformsOpen ? <ChevronLeft size={24} aria-hidden="true" /> : <X size={23} aria-hidden="true" />}
              </span>
            </button>
            <h2>{platformsOpen ? '平台管理' : '设置'}</h2>
          </header>
          {platformsOpen ? (
            <PlatformManagementPage active={open} accounts={accounts} onAccount={onAccount} platforms={platforms} current={current}
              order={dockOrder} onChange={onDockChange} />
          ) : (
            <div className="settings-group">
              <button className="settings-start" ref={startLink} type="button" onClick={onStart}
                aria-haspopup="menu" aria-controls={pickingStart ? 'start-page-menu' : undefined} aria-expanded={pickingStart}>
                <House size={20} aria-hidden="true" />
                <span className="setting-caption">
                  <span>设置起始页</span>
                  <span className="start-page-value">{platforms.find(p => p.value === startPage)?.label}</span>
                </span>
                <ChevronsUpDown size={18} aria-hidden="true" />
              </button>
              <button className="settings-platforms" ref={platformsRef} type="button" onClick={onPlatforms}>
                <Layers size={20} strokeWidth={2} aria-hidden="true" />
                <span>平台管理</span>
                <ChevronRight size={18} strokeWidth={2.5} aria-hidden="true" />
              </button>
            </div>
          )}
        </div>
        {pickingStart && (
          <StartPagePicker platforms={platforms} selected={startPage} onChoose={onChoose} onCancel={onBack} />
        )}
      </div>
    </div>
  )
}
