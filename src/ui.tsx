import { useEffect, useRef, type ReactNode } from 'react'
import { HugeiconsIcon } from '@hugeicons/react'
import Add01Icon from '@hugeicons/core-free-icons/Add01Icon'
import ArrowRight01Icon from '@hugeicons/core-free-icons/ArrowRight01Icon'
import ArrowUpRight01Icon from '@hugeicons/core-free-icons/ArrowUpRight01Icon'
import Bookmark02Icon from '@hugeicons/core-free-icons/Bookmark02Icon'
import Cancel01Icon from '@hugeicons/core-free-icons/Cancel01Icon'
import Delete02Icon from '@hugeicons/core-free-icons/Delete02Icon'
import Edit02Icon from '@hugeicons/core-free-icons/Edit02Icon'
import Home03Icon from '@hugeicons/core-free-icons/Home03Icon'
import Image01Icon from '@hugeicons/core-free-icons/Image01Icon'
import InformationCircleIcon from '@hugeicons/core-free-icons/InformationCircleIcon'
import Layers01Icon from '@hugeicons/core-free-icons/Layers01Icon'
import Link01Icon from '@hugeicons/core-free-icons/Link01Icon'
import RefreshIcon from '@hugeicons/core-free-icons/RefreshIcon'
import Shield01Icon from '@hugeicons/core-free-icons/Shield01Icon'
import SlidersHorizontalIcon from '@hugeicons/core-free-icons/SlidersHorizontalIcon'
import SourceCodeIcon from '@hugeicons/core-free-icons/SourceCodeIcon'
import UserIcon from '@hugeicons/core-free-icons/UserIcon'
import { names, platforms, type Platform } from './data/model'

const icons = {
  add: Add01Icon,
  next: ArrowRight01Icon,
  open: ArrowUpRight01Icon,
  saved: Bookmark02Icon,
  close: Cancel01Icon,
  delete: Delete02Icon,
  edit: Edit02Icon,
  home: Home03Icon,
  image: Image01Icon,
  info: InformationCircleIcon,
  sources: Layers01Icon,
  link: Link01Icon,
  refresh: RefreshIcon,
  privacy: Shield01Icon,
  filter: SlidersHorizontalIcon,
  code: SourceCodeIcon,
  profile: UserIcon,
}
export type SymbolName = keyof typeof icons
export function Icon({
  name,
  size = 22,
  filled = false,
}: {
  name: SymbolName
  size?: number
  filled?: boolean
}) {
  return (
    <HugeiconsIcon
      icon={icons[name]}
      size={size}
      fill={filled ? 'currentColor' : 'none'}
      strokeWidth={1.8}
      aria-hidden
    />
  )
}

export function Logo() {
  return (
    <svg className="brand-mark" viewBox="0 0 36 36" fill="none" aria-hidden>
      <path
        d="M3 25C11 20 5 11 13 6M13 30C21 25 15 11 23 6M23 30C31 25 25 16 33 11"
        stroke="currentColor"
        strokeWidth="5.5"
        strokeLinecap="round"
      />
    </svg>
  )
}

export function Network({ platform }: { platform: Platform }) {
  return (
    <span className={'network ' + platform} aria-hidden>
      {platform === 'ig' ? (
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.1">
          <rect x="2.7" y="2.7" width="18.6" height="18.6" rx="5.5" />
          <circle cx="12" cy="12" r="4.55" />
          <circle cx="17.7" cy="6.45" r="1.25" stroke="none" fill="currentColor" />
        </svg>
      ) : (
        <svg viewBox="0 0 24 24" fill="currentColor">
          <path d="M18.9 2H22l-7.8 8.9L23 22h-6.9l-5.4-7.1L4.4 22H1.2l8-9.2L1 2h7.1l4.9 6.5L18.9 2Zm-1.8 18h2L7 3.9H4.8L17.1 20Z" />
        </svg>
      )}
    </span>
  )
}

export function Circle({
  icon,
  label,
  onClick,
  selected,
  accent = false,
  disabled = false,
}: {
  icon: SymbolName
  label: string
  onClick: () => void
  selected?: boolean
  accent?: boolean
  disabled?: boolean
}) {
  return (
    <button
      type="button"
      aria-label={label}
      aria-pressed={selected}
      disabled={disabled}
      className={'circle' + (accent ? ' accent' : '')}
      onClick={onClick}
    >
      <Icon name={icon} size={icon === 'add' ? 25 : 22} filled={selected} />
    </button>
  )
}

export type Filter = 'all' | Platform
export function Filters({
  value,
  change,
  children,
}: {
  value: Filter
  change: (value: Filter) => void
  children?: ReactNode
}) {
  return (
    <div className="filters" role="group" aria-label="平台筛选">
      <button className="filter" aria-pressed={value === 'all'} onClick={() => change('all')}>
        全部
      </button>
      {platforms.map((id) => (
        <button className="filter" key={id} aria-pressed={value === id} onClick={() => change(id)}>
          <Network platform={id} />
          <span className={id === 'x' ? 'sr-only' : undefined}>{names[id]}</span>
        </button>
      ))}
      {children}
    </div>
  )
}

export function Empty({
  icon,
  title,
  hint,
  action,
  run,
}: {
  icon: SymbolName
  title: string
  hint: string
  action: string
  run: () => void
}) {
  return (
    <div className="empty">
      <span className="tile">
        <Icon name={icon} size={30} />
      </span>
      <h2>{title}</h2>
      <p>{hint}</p>
      <button className="primary compact" onClick={run}>
        {action}
      </button>
    </div>
  )
}

export function Row({
  icon,
  title,
  detail,
  onClick,
  checked,
  danger = false,
}: {
  icon: SymbolName
  title: string
  detail?: string
  onClick: () => void
  checked?: boolean
  danger?: boolean
}) {
  return (
    <button
      type="button"
      className={'row' + (danger ? ' danger' : '')}
      onClick={onClick}
      role={checked === undefined ? undefined : 'switch'}
      aria-checked={checked}
    >
      <Icon name={icon} />
      <span className="grow">
        {title}
        {detail && <small>{detail}</small>}
      </span>
      {checked === undefined ? <Icon name="next" size={18} /> : <span className="switch" aria-hidden />}
    </button>
  )
}

export function Sheet({
  title,
  children,
  close,
  locked,
}: {
  title: string
  children: ReactNode
  close: () => void
  locked?: boolean
}) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const sheet = ref.current!
    sheet.showModal()
    return () => sheet.close()
  }, [])
  return (
    <dialog
      ref={ref}
      aria-labelledby="sheet-title"
      onCancel={(event) => {
        event.preventDefault()
        if (!locked) close()
      }}
      onClick={(event) => {
        if (event.target === ref.current && !locked) close()
      }}
    >
      <div className="sheet">
        <header>
          <h2 id="sheet-title">{title}</h2>
          <Circle icon="close" label="关闭" onClick={close} disabled={locked} />
        </header>
        {children}
      </div>
    </dialog>
  )
}
